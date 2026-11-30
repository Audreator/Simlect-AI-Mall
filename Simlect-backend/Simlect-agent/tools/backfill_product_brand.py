"""
商品品牌回填脚本（独立 CLI，不进入 Agent 运行时）。

用途：
  分页拉取 brand_status=0 且 brand 为空的商品，用 LLM 只根据商品名/描述/属性抽取品牌；
  置信度达标的商品回填为 brand_status=1（待复核），由管理端「品牌复核」页确认后才参与筛选。

用法：
  cd Simlect-backend/Simlect-agent
  .venv\\Scripts\\python.exe tools\\backfill_product_brand.py --dry-run --limit 10
  .venv\\Scripts\\python.exe tools\\backfill_product_brand.py --limit 100 --sleep 0.2

环境变量：
  JAVA_WEB_URL             Java 网关地址（默认 http://localhost:8080）
  SIMLECT_INTERNAL_TOKEN   服务间内部令牌
  LLM_API_KEY / LLM_BASE_URL / LLM_MODEL
  PRODUCT_BRAND_LLM_MODEL  可选，覆盖 LLM_MODEL

约束：
  - 只调用 /internal/product/agent/* 内部接口，不直连数据库；
  - 不修改 Agent 运行时配置；
  - 幂等：只处理品牌缺失商品，写回后 status=1 不再被列表返回。
"""

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENV_FILE = os.path.join(BASE_DIR, ".env")

MIN_CONFIDENCE = 0.6
HTTP_TIMEOUT = 30
LLM_TIMEOUT = 60


def load_env_file(path):
    """极简 .env 读取：不覆盖已存在的环境变量。"""
    if not os.path.isfile(path):
        return
    with open(path, "r", encoding="utf-8") as handle:
        for raw in handle:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            key = key.strip()
            value = value.strip().strip('"').strip("'")
            if key and key not in os.environ:
                os.environ[key] = value


def env(name, default=""):
    value = os.environ.get(name)
    return default if value is None or value == "" else value


def post_json(url, body, headers, timeout):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(url, data=data, headers=headers, method="POST")
    with urllib.request.urlopen(request, timeout=timeout) as response:
        text = response.read().decode("utf-8")
    return json.loads(text) if text else {}


class BackfillClient:
    def __init__(self, base_url, internal_token):
        self.base_url = base_url.rstrip("/")
        self.headers = {
            "Content-Type": "application/json",
            "X-Internal-Token": internal_token,
        }

    def _post(self, path, body, retries=3):
        last_error = None
        for attempt in range(1, retries + 1):
            try:
                payload = post_json(self.base_url + path, body, self.headers, HTTP_TIMEOUT)
                if payload.get("code") != 200:
                    raise RuntimeError("Java 返回错误: %s" % payload.get("info"))
                return payload.get("data")
            except Exception as exc:  # noqa: BLE001 - CLI 需要展示可读错误
                last_error = exc
                if attempt < retries:
                    time.sleep(min(2 ** attempt, 5))
        raise RuntimeError("调用 %s 失败: %s" % (path, last_error))

    def list_missing_brand(self, page_no, page_size):
        return self._post(
            "/internal/product/agent/listMissingBrand",
            {"pageNo": page_no, "pageSize": page_size},
        )

    def update_brand(self, product_id, brand, confidence):
        return self._post(
            "/internal/product/agent/updateBrand",
            {
                "productId": product_id,
                "brand": brand,
                "brandStatus": 1,
                "source": "llm",
                "confidence": confidence,
            },
        )


def call_llm(api_key, base_url, model, product):
    """调用 OpenAI 兼容接口抽取品牌，返回 (brand, confidence)。"""
    system_prompt = (
        "你是电商商品品牌抽取器。只能根据给定的商品名称、描述、属性判断品牌；"
        "不要根据常识臆造。无法确定时 brand 返回空字符串，confidence 返回 0。"
        '只输出 JSON：{"brand":"...","confidence":0.0}'
    )
    properties = product.get("propertyValues") or []
    property_text = "，".join(
        "%s:%s" % (item.get("propertyName") or "", item.get("propertyValue") or "")
        for item in properties
    )
    user_prompt = (
        "商品名称：%s\n商品描述：%s\n商品属性：%s"
        % (
            (product.get("productName") or "")[:200],
            (product.get("productDesc") or "")[:800],
            property_text[:500],
        )
    )
    body = {
        "model": model,
        "temperature": 0,
        "response_format": {"type": "json_object"},
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_prompt},
        ],
    }
    headers = {
        "Content-Type": "application/json",
        "Authorization": "Bearer %s" % api_key,
    }
    last_error = None
    for attempt in range(1, 4):
        try:
            payload = post_json(base_url.rstrip("/") + "/chat/completions", body, headers, LLM_TIMEOUT)
            content = payload["choices"][0]["message"]["content"].strip()
            if content.startswith("```"):
                content = content.strip("`")
                if content.startswith("json"):
                    content = content[4:]
            parsed = json.loads(content)
            brand = (parsed.get("brand") or "").strip()
            confidence = float(parsed.get("confidence") or 0)
            return brand, confidence
        except Exception as exc:  # noqa: BLE001 - 有限重试后放弃该商品
            last_error = exc
            if attempt < 3:
                time.sleep(attempt)
    print("[warn] LLM 抽取失败 productId=%s: %s" % (product.get("productId"), last_error), file=sys.stderr)
    return "", 0.0


def iter_missing_products(client, page_size, limit):
    page_no = 1
    processed = 0
    while True:
        data = client.list_missing_brand(page_no, page_size) or {}
        products = data.get("list") or []
        if not products:
            return
        for product in products:
            if limit and processed >= limit:
                return
            processed += 1
            yield product
        page_total = int(data.get("pageTotal") or 0)
        if page_total and page_no >= page_total:
            return
        page_no += 1


def main():
    load_env_file(ENV_FILE)

    parser = argparse.ArgumentParser(description="商品品牌 LLM 回填（写入待复核状态）")
    parser.add_argument("--dry-run", action="store_true", help="只打印候选商品，不调用 LLM、不写库")
    parser.add_argument("--limit", type=int, default=100, help="本次最多处理商品数，0 表示不限制")
    parser.add_argument("--page-size", type=int, default=20, help="每页拉取数量（最大 100）")
    parser.add_argument("--sleep", type=float, default=0.2, help="每个商品之间的等待秒数")
    args = parser.parse_args()

    base_url = env("JAVA_WEB_URL", "http://localhost:8080")
    internal_token = env("SIMLECT_INTERNAL_TOKEN")
    api_key = env("LLM_API_KEY")
    llm_base_url = env("LLM_BASE_URL", "https://api.deepseek.com")
    model = env("PRODUCT_BRAND_LLM_MODEL") or env("LLM_MODEL", "deepseek-flash")

    if not internal_token:
        print("缺少 SIMLECT_INTERNAL_TOKEN", file=sys.stderr)
        return 2
    if not args.dry_run and not api_key:
        print("缺少 LLM_API_KEY（dry-run 可跳过）", file=sys.stderr)
        return 2

    page_size = max(1, min(args.page_size, 100))
    client = BackfillClient(base_url, internal_token)

    scanned = 0
    updated = 0
    skipped = 0
    failed = 0
    seen = set()

    for product in iter_missing_products(client, page_size, args.limit):
        product_id = product.get("productId")
        if not product_id or product_id in seen:
            continue
        seen.add(product_id)
        scanned += 1

        if args.dry_run:
            print("[dry-run] %s %s" % (product_id, product.get("productName")))
            continue

        try:
            brand, confidence = call_llm(api_key, llm_base_url, model, product)
        except Exception as exc:  # noqa: BLE001
            failed += 1
            print("[warn] 抽取异常 productId=%s: %s" % (product_id, exc), file=sys.stderr)
            continue

        if not brand or confidence < MIN_CONFIDENCE:
            skipped += 1
            print("[skip] %s 无可信品牌 brand=%r confidence=%.2f" % (product_id, brand, confidence))
            continue

        try:
            client.update_brand(product_id, brand, confidence)
            updated += 1
            print("[ok] %s -> %s (%.2f)" % (product_id, brand, confidence))
        except Exception as exc:  # noqa: BLE001
            failed += 1
            print("[warn] 写回失败 productId=%s: %s" % (product_id, exc), file=sys.stderr)

        if args.sleep > 0:
            time.sleep(args.sleep)

    print(
        "完成：扫描 %d，写入待复核 %d，低置信跳过 %d，失败 %d%s"
        % (scanned, updated, skipped, failed, "（dry-run 未写库）" if args.dry_run else "")
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
