"""
================================================================================
文件：services/action_execute_service.py
角色：用户确认后，真正调 Java 写接口（退款/确认收货/评价…）
================================================================================

【这个文件干什么】
1) JavaBridge：用**用户 token** 表单 POST Gateway /api/order/...
2) ActionExecuteService：按 pending.actionType 分发到 bridge 方法

【流程】
用户点确认 → pending_action_service.confirm(executor=...)
  → ActionExecuteService.execute(pending, token)
  → 解析 paramsJson → 按 actionType 调 JavaBridge 对应方法
  → Java Gateway /api/order/** 执行业务写操作

【为何不用 Internal Token】
写操作必须走用户登录态与 Java 现有鉴权/风控；内部令牌只给 Agent 只读。

【和 java_internal_client 的区别】
| java_internal_client     | 本文件 JavaBridge           |
|--------------------------|----------------------------|
| /internal/** + X-Internal-Token | /api/** + 用户 token  |
| 只读查询                  | 确认后的写操作              |

【关联】
pending_action_service、api/routes/agent.py confirmAction、Java OrderController
================================================================================
"""

import httpx  # import：异步 HTTP 客户端 — 用于 POST 表单/JSON 到 Java Gateway 用户 API
import structlog  # import：结构化日志 — 便于排查 Java 调用失败

from app.config.settings import get_settings  # import：读取 java_web_url 等配置 — Gateway 地址
from app.services.redis_service import redis_service  # 读取 clientType 选择支付渠道

logger = structlog.get_logger()  # 获取本模块 logger（当前类内未直接使用，保留供后续扩展）


class JavaBridge:  # Java Web 桥接类 — 封装对用户 /api/** 接口的 HTTP 调用，类比 @FeignClient
    """用用户登录 token 调 Java Gateway /api/** 写接口。"""

    async def _post_form(self, token: str, path: str, data: dict) -> dict:  # 通用表单 POST — 带用户鉴权 token

        settings = get_settings()  # 读取配置 — java_web_url 指向 Gateway
        url = f"{settings.java_web_url.rstrip('/')}/api{path}"  # 拼接 URL — /api + /order/refundOrder 等

        # async with ~ Java try-with-resources：自动关闭 HTTP 连接
        async with httpx.AsyncClient(timeout=30) as client:  # 30 秒超时 — 写操作可能较慢
            resp = await client.post(
                url,  # 完整 Gateway URL
                data=data,  # application/x-www-form-urlencoded 表单 — 对应 Java @RequestParam
                headers={"token": token},  # Header 传 token — Java 鉴权过滤器从此读取
                cookies={"token": token},  # Cookie 也传 token — 兼容部分老接口只读 Cookie
            )
            resp.raise_for_status()  # HTTP 非 2xx 抛 httpx.HTTPStatusError
            return resp.json()  # 解析 JSON 响应 → dict — 通常含 status/info/data 字段

    async def _post_json(self, token: str, path: str, body: dict) -> dict:  # 通用 JSON POST — 下单接口用

        settings = get_settings()
        url = f"{settings.java_web_url.rstrip('/')}/api{path}"
        async with httpx.AsyncClient(timeout=30) as client:
            resp = await client.post(
                url,
                json=body,
                headers={"token": token},
                cookies={"token": token},
            )
            resp.raise_for_status()
            return resp.json()

    async def place_order(self, token: str, body: dict) -> dict:  # 提交订单 — POST /api/order/postOrder

        result = await self._post_json(token, "/order/postOrder", body)
        if result.get("status") != "success":
            raise ValueError(result.get("info") or "下单失败")
        return result.get("data") or {}

    async def sign_in(self, token: str) -> None:  # 每日签到 — POST /api/sign/sign

        result = await self._post_form(token, "/sign/sign", {})
        if result.get("status") != "success":
            raise ValueError(result.get("info") or "签到失败")

    async def refund_order(self, token: str, order_item_id: str) -> str:  # 执行退款 — POST /api/order/refundOrder

        result = await self._post_form(token, "/order/refundOrder", {"orderItemId": order_item_id})  # 表单 POST
        if result.get("status") == "success":  # Java ResponseVO.status == "success" 表示业务成功
            return f"订单项 {order_item_id} 退款已处理完成"  # 返回给用户看的成功文案
        raise ValueError(result.get("info") or "退款失败")  # 业务失败抛 ValueError — confirm 捕获后返回前端

    async def confirm_order(self, token: str, order_id: str) -> str:  # 确认收货 — POST /api/order/confirmOrder

        result = await self._post_form(token, "/order/confirmOrder", {"orderId": order_id})  # 表单 POST
        if result.get("status") == "success":
            return f"订单 {order_id} 已确认收货"  # 成功文案
        raise ValueError(result.get("info") or "确认收货失败")  # 失败抛异常

    async def post_comment(
        self,
        token: str,  # 用户登录 token
        order_id: str,  # 订单 ID
        content: str,  # 评价正文
        star: int,  # 星级 1-5
    ) -> str:  # 提交商品评价 — POST /api/order/comment/postComment

        result = await self._post_form(
            token,
            "/order/comment/postComment",  # 评价接口路径
            {"orderId": order_id, "commentContent": content, "star": star},  # 三个表单字段 — camelCase 键名
        )
        if result.get("status") == "success":
            return f"订单 {order_id} 评价成功"
        raise ValueError(result.get("info") or "评价失败")

    async def post_recomment(
        self,
        token: str,  # 用户登录 token
        order_id: str,  # 订单 ID
        content: str,  # 追评正文
    ) -> str:  # 提交追评 — POST /api/order/comment/postReComment

        result = await self._post_form(
            token,
            "/order/comment/postReComment",  # 追评接口路径
            {"orderId": order_id, "reCommentContent": content},  # 追评正文字段名与首次评价不同
        )
        if result.get("status") == "success":
            return f"订单 {order_id} 追评成功"
        raise ValueError(result.get("info") or "追评失败")


java_bridge = JavaBridge()  # 模块级桥接单例 — ActionExecuteService 构造时注入使用


class ActionExecuteService:  # 操作执行服务 — 根据 pending.actionType 分发到 JavaBridge 对应方法

    def __init__(self):
        self._bridge = java_bridge  # 注入 JavaBridge 实例 — 类似 @Autowired private JavaBridge bridge

    async def execute(self, pending: dict, token: str) -> tuple[str, dict | None]:  # 执行 pending — 返回 (文案, 数据)

        action_type = pending.get("actionType")  # 从 pending Map 取操作类型 — REFUND / CONFIRM_RECEIPT 等
        import json  # 局部 import — 仅在 execute 内使用，避免模块顶部循环依赖
        params = json.loads(pending.get("paramsJson") or "{}")  # JSON 字符串 → dict — 空则解析为 {}

        if action_type == "REFUND":  # 退款分支
            order_item_id = params.get("orderItemId")  # 从 params 取订单项 ID
            if not order_item_id:  # 参数缺失 — create_pending 时应有，此处防御性检查
                raise ValueError("退款参数缺失，请重新发起提案")  # 引导用户重新走 PROPOSE_REFUND
            return await self._bridge.refund_order(token, order_item_id), None  # 调 Java 退款接口

        if action_type == "CONFIRM_RECEIPT":  # 确认收货分支
            order_id = params.get("orderId")  # 取订单 ID
            if not order_id:
                raise ValueError("确认收货参数缺失，请重新发起提案")
            return await self._bridge.confirm_order(token, order_id), None  # 调 Java 确认收货

        if action_type == "PRODUCT_REVIEW":  # 首次评价分支
            order_id = params.get("orderId")  # 订单 ID
            content = params.get("commentContent")  # 评价正文
            star = params.get("star")  # 星级 — 可能是 int 或 str
            if not order_id or not content or star is None:  # star=0 合法但 None 不合法 — 用 is None 判断
                raise ValueError("评价参数缺失，请重新发起提案")
            return await self._bridge.post_comment(token, order_id, content, int(star)), None  # star 强制转 int

        if action_type == "RECOMMENT":  # 追评分支
            order_id = params.get("orderId")
            content = params.get("reCommentContent")  # 追评正文字段 — 与 PRODUCT_REVIEW 的 commentContent 不同
            if not order_id or not content:
                raise ValueError("追评参数缺失，请重新发起提案")
            return await self._bridge.post_recomment(token, order_id, content), None  # 调 Java 追评接口

        if action_type == "PLACE_ORDER":  # 直接下单：无优惠券，创建订单后跳支付页
            return await self._place_order(pending, params, token)

        if action_type == "CHECKOUT_HANDOFF":  # 结算跳转：不建单，前端写 checkout session
            items = self._handoff_items(params)
            if not items:
                raise ValueError("结算商品参数缺失，请重新发起提案")
            address_id = params.get("addressId")
            return (
                "请确认商品与收货地址后提交订单",
                {"handoff": "checkout", "items": items, "addressId": address_id},
            )

        if action_type == "SIGN_IN":  # 每日签到
            try:
                await self._bridge.sign_in(token)
            except ValueError as e:
                if "已经签到" in str(e):
                    return "今天已经签到过了", {"signed": True}
                raise
            return "签到成功", {"signed": True}

        raise ValueError("该操作不支持执行")  # 未知 actionType — 防御性分支，不应走到这里

    async def _place_order(self, pending: dict, params: dict, token: str) -> tuple[str, dict | None]:
        address_id = params.get("addressId")
        if not address_id:
            raise ValueError("收货地址缺失，请重新发起提案")
        items = self._handoff_items(params)
        if not items:
            raise ValueError("下单商品参数缺失，请重新发起提案")
        order_list = [
            {
                "productId": item["productId"],
                "propertyValueIds": item["propertyValueIds"],
                "buyCount": int(item.get("buyCount") or 1),
            }
            for item in items
        ]
        try:
            client_type = await redis_service.get_client_type(pending.get("userId") or "")
        except Exception:
            client_type = None
        pay_method = "alipay_pc" if client_type == "pc" else "alipay_wap"  # PC/WAP 支付渠道
        body = {
            "payMethod": pay_method,
            "addressId": str(address_id),
            "orderFrom": 0,
            "orderList": order_list,
        }
        data = await self._bridge.place_order(token, body)
        order_id = data.get("orderId") or data.get("order_id")
        pay_order_id = data.get("payOrderId") or data.get("pay_order_id")
        amount = data.get("amount")
        if not pay_order_id:
            raise ValueError("下单成功但未返回支付单号，请到订单列表查看")
        return (
            "下单成功，正在跳转支付页",
            {
                "orderId": order_id,
                "payOrderId": pay_order_id,
                "amount": amount,
                "redirectUrl": f"/payment/{pay_order_id}",
            },
        )

    @staticmethod
    def _handoff_items(params: dict) -> list[dict]:
        raw_items = params.get("orderItems") or params.get("items") or []
        items: list[dict] = []
        for item in raw_items[:5]:
            if not isinstance(item, dict):
                continue
            product_id = item.get("productId") or item.get("product_id")
            property_value_ids = item.get("propertyValueIds") or item.get("property_value_ids")
            if not product_id or not property_value_ids:
                continue
            price = item.get("price")
            if price is None:
                price = item.get("itemAmount")
            items.append(
                {
                    "productId": str(product_id),
                    "propertyValueIds": str(property_value_ids),
                    "propertyValueIdHash": item.get("propertyValueIdHash")
                    or item.get("property_value_id_hash"),
                    "buyCount": int(item.get("buyCount") or item.get("buy_count") or 1),
                    "productName": item.get("productName") or item.get("product_name"),
                    "cover": item.get("cover"),
                    "price": price,
                    "propertyData": item.get("propertyData") or item.get("property_data") or [],
                }
            )
        return items


action_execute_service = ActionExecuteService()  # 模块级单例 — confirmAction API 路由 import 并作为 executor 传入
