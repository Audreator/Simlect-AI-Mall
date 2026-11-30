"""商品筛选与画像软排序测试：价格/品牌/分类/库存/排序与空结果提示。"""

from app.services.product_search_query import (
    build_brand_lookup,
    build_category_lookup,
    parse_search_constraints,
)
import pytest

from app.services import commerce_client as commerce_module
from app.services.product_service import (
    filter_products_by_constraints,
    filter_products_by_stock,
    format_search_tool_message,
    rank_products_by_profile,
    sort_products,
)

BRANDS = build_brand_lookup(["小米", "Apple"])
CATEGORIES = build_category_lookup(
    [
        {"categoryId": "C1", "categoryName": "手机"},
        {"categoryId": "C2", "categoryName": "零食"},
    ]
)


def test_parse_price_below():
    c = parse_search_constraints("100元以下的零食", BRANDS, CATEGORIES)
    assert c.max_price == 100
    assert c.min_price is None
    assert c.category_id == "C2"
    assert c.explicit is True


def test_parse_price_range_and_min():
    c = parse_search_constraints("100到200元的手机", BRANDS, CATEGORIES)
    assert (c.min_price, c.max_price) == (100, 200)
    assert c.category_id == "C1"

    c2 = parse_search_constraints("不超过200", BRANDS, CATEGORIES)
    assert c2.max_price == 200
    c3 = parse_search_constraints("200以上", BRANDS, CATEGORIES)
    assert c3.min_price == 200


def test_parse_brand_sort_and_stock():
    c = parse_search_constraints("小米手机有货，按销量排序", BRANDS, CATEGORIES)
    assert c.brand == "小米"
    assert c.category_id == "C1"
    assert c.in_stock is True
    assert c.sort == "sales"

    assert parse_search_constraints("价格从低到高", BRANDS, CATEGORIES).sort == "priceAsc"
    assert parse_search_constraints("价格从高到低", BRANDS, CATEGORIES).sort == "priceDesc"


def test_vague_preference_is_not_hard_filter():
    c = parse_search_constraints("想要便宜点的高端货", BRANDS, CATEGORIES)
    assert c.explicit is False
    assert c.max_price is None
    assert c.brand is None


def test_filter_products_by_constraints():
    products = [
        {"product_id": "1", "brand": "小米", "category_id": "C1", "min_price": 99, "max_price": 199},
        {"product_id": "2", "brand": "Apple", "category_id": "C1", "min_price": 599, "max_price": 699},
        {"product_id": "3", "brand": None, "category_id": "C2", "min_price": 10, "max_price": 20},
    ]
    c = parse_search_constraints("100到200元的小米手机", BRANDS, CATEGORIES)
    kept = filter_products_by_constraints(products, c)
    assert [p["product_id"] for p in kept] == ["1"]

    c2 = parse_search_constraints("100元以下", BRANDS, CATEGORIES)
    assert [p["product_id"] for p in filter_products_by_constraints(products, c2)] == ["1", "3"]


def test_empty_message_mentions_conditions():
    c = parse_search_constraints("100元以下的小米手机", BRANDS, CATEGORIES)
    msg = format_search_tool_message("小米手机", None, [], "none", c)
    assert "未找到符合" in msg
    assert "100元以下" in msg
    assert "放宽" in msg


def test_profile_soft_ranking_does_not_drop_products():
    products = [
        {"product_id": "1", "brand": "Apple", "category_id": "C1", "min_price": 599, "max_price": 699},
        {"product_id": "2", "brand": "小米", "category_id": "C1", "min_price": 199, "max_price": 299},
    ]
    profile = {
        "preferences": {
            "categories": ["手机"],
            "brands": ["小米"],
            "priceRange": {"min": 100, "max": 300},
        }
    }
    ranked = rank_products_by_profile(products, profile, {"C1": "手机"})
    assert {p["product_id"] for p in ranked} == {"1", "2"}
    assert ranked[0]["product_id"] == "2"


@pytest.mark.asyncio
async def test_stock_filter(monkeypatch):
    async def totals(_ids):
        return {"1": 3, "2": 0}

    monkeypatch.setattr(commerce_module.commerce_client, "get_stock_totals", totals)
    products = [{"product_id": "1"}, {"product_id": "2"}]
    c = parse_search_constraints("有货", BRANDS, CATEGORIES)
    kept = await filter_products_by_stock(products, c)
    assert [p["product_id"] for p in kept] == ["1"]


@pytest.mark.asyncio
async def test_stock_filter_failure_does_not_block(monkeypatch):
    async def boom(_ids):
        raise RuntimeError("stock down")

    monkeypatch.setattr(commerce_module.commerce_client, "get_stock_totals", boom)
    products = [{"product_id": "1"}]
    c = parse_search_constraints("有货", BRANDS, CATEGORIES)
    assert await filter_products_by_stock(products, c) == products


def test_explicit_sort_wins():
    products = [
        {"product_id": "1", "min_price": 299},
        {"product_id": "2", "min_price": 99},
    ]
    assert [p["product_id"] for p in sort_products(products, "priceAsc")] == ["2", "1"]
    assert [p["product_id"] for p in sort_products(products, "priceDesc")] == ["1", "2"]
