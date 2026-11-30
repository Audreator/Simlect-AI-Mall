package com.simlect.controller.internal;

import com.simlect.component.RedisComponent;
import com.simlect.controller.AGlobalExceptionHandlerController;
import com.simlect.api.support.StockFeignSupport;
import com.simlect.biz.ProductInfoService;
import com.simlect.entity.po.ProductInfo;
import com.simlect.entity.po.ProductPropertyValue;
import com.simlect.entity.po.ProductSku;
import com.simlect.entity.query.ProductInfoQuery;
import com.simlect.entity.query.ProductPropertyValueQuery;
import com.simlect.entity.query.ProductSkuQuery;
import com.simlect.mappers.ProductInfoMapper;
import com.simlect.mappers.ProductPropertyValueMapper;
import com.simlect.mappers.ProductSkuMapper;
import com.simlect.utils.AuthCookieHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ProductAgentInternalControllerTest {

    @Mock
    private RedisComponent redisComponent;
    @Mock
    private AuthCookieHelper authCookieHelper;
    @Mock
    private ProductInfoMapper<ProductInfo, ProductInfoQuery> productInfoMapper;
    @Mock
    private ProductSkuMapper<ProductSku, ProductSkuQuery> productSkuMapper;
    @Mock
    private ProductPropertyValueMapper<ProductPropertyValue, ProductPropertyValueQuery> productPropertyValueMapper;
    @Mock
    private com.simlect.mappers.SysCategoryMapper<com.simlect.entity.po.SysCategory, com.simlect.entity.query.SysCategoryQuery> sysCategoryMapper;
    @Mock
    private StockFeignSupport stockFeignSupport;
    @Mock
    private ProductInfoService productInfoService;

    @InjectMocks
    private ProductAgentInternalController productAgentInternalController;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(productAgentInternalController)
                .setControllerAdvice(new AGlobalExceptionHandlerController())
                .build();
    }

    @Test
    void searchOnSale_filtersAndReturnsCards() throws Exception {
        ProductInfo product = new ProductInfo();
        product.setProductId("P1");
        product.setProductName("牛肉干");
        product.setCover("a.jpg");
        product.setMinPrice(new java.math.BigDecimal("10"));
        when(productInfoMapper.selectList(any())).thenReturn(List.of(product));

        mockMvc.perform(post("/internal/product/agent/searchOnSale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keyword\":\"牛肉\",\"hotSale\":true,\"limit\":99}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.data[0].productId").value("P1"))
                .andExpect(jsonPath("$.data[0].productName").value("牛肉干"))
                .andExpect(jsonPath("$.data[0].totalSale").isEmpty());

        verify(productInfoMapper).selectList(argThat(q ->
                q.getProductNameFuzzy() != null && q.getOrderBy().contains("total_sale")));
    }

    @Test
    void searchOnSale_categoryKeyword_parsesCategoryId() throws Exception {
        when(productInfoMapper.selectList(any())).thenReturn(List.of());

        mockMvc.perform(post("/internal/product/agent/searchOnSale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keyword\":\"category:C1\",\"limit\":5}"))
                .andExpect(status().isOk());

        verify(productInfoMapper).selectList(argThat(q ->
                "C1".equals(q.getCategoryId()) && q.getProductNameFuzzy() == null));
    }

    @Test
    void getDetail_returnsSkusAndProperties() throws Exception {
        ProductInfo product = new ProductInfo();
        product.setProductId("P1");
        product.setProductName("牛肉干");
        product.setProductDesc("好吃的");
        when(productInfoMapper.selectByProductId("P1")).thenReturn(product);
        ProductSku sku = new ProductSku();
        when(productSkuMapper.selectList(any())).thenReturn(List.of(sku));
        ProductPropertyValue pv = new ProductPropertyValue();
        when(productPropertyValueMapper.selectList(any())).thenReturn(List.of(pv));

        mockMvc.perform(post("/internal/product/agent/getDetail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"P1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productName").value("牛肉干"))
                .andExpect(jsonPath("$.data.description").value("好吃的"));
    }

    @Test
    void getDetail_missingProductId_returnsNull() throws Exception {
        mockMvc.perform(post("/internal/product/agent/getDetail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void getDetail_notFound_returnsNull() throws Exception {
        when(productInfoMapper.selectByProductId("P1")).thenReturn(null);

        mockMvc.perform(post("/internal/product/agent/getDetail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"P1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void searchOnSale_appliesBrandPriceSortAndStock() throws Exception {
        ProductInfo p1 = new ProductInfo();
        p1.setProductId("P1");
        p1.setProductName("跑步鞋");
        p1.setBrand("Nike");
        p1.setBrandStatus(2);
        ProductInfo p2 = new ProductInfo();
        p2.setProductId("P2");
        p2.setProductName("断货鞋");
        when(productInfoMapper.selectList(any())).thenReturn(List.of(p1, p2));
        when(stockFeignSupport.batchTotals(any())).thenReturn(Map.of("P1", 5, "P2", 0));

        mockMvc.perform(post("/internal/product/agent/searchOnSale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"brand\":\"Nike\",\"minPrice\":100,\"maxPrice\":500,"
                                + "\"inStock\":true,\"sort\":\"priceAsc\",\"limit\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].productId").value("P1"))
                .andExpect(jsonPath("$.data[0].brand").value("Nike"));

        verify(productInfoMapper).selectList(argThat(q ->
                "Nike".equals(q.getBrand())
                        && Integer.valueOf(2).equals(q.getBrandStatus())
                        && q.getMinPrice() != null
                        && q.getMaxPrice() != null
                        && "p.min_price asc".equals(q.getOrderBy())));
    }

    @Test
    void searchOnSale_priceDescSort() throws Exception {
        when(productInfoMapper.selectList(any())).thenReturn(List.of());

        mockMvc.perform(post("/internal/product/agent/searchOnSale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sort\":\"priceDesc\"}"))
                .andExpect(status().isOk());

        verify(productInfoMapper).selectList(argThat(q -> "p.min_price desc".equals(q.getOrderBy())));
    }

    @Test
    void getDetail_fillsSkuStock() throws Exception {
        ProductInfo product = new ProductInfo();
        product.setProductId("P1");
        product.setProductName("牛肉干");
        product.setBrand("某某");
        product.setBrandStatus(2);
        when(productInfoMapper.selectByProductId("P1")).thenReturn(product);
        ProductSku sku = new ProductSku();
        sku.setPropertyValueIdHash("h1");
        when(productSkuMapper.selectList(any())).thenReturn(List.of(sku));
        when(productPropertyValueMapper.selectList(any())).thenReturn(List.of());
        when(stockFeignSupport.getAvailable("P1", "h1")).thenReturn(7);

        mockMvc.perform(post("/internal/product/agent/getDetail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"P1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skus[0].stock").value(7))
                .andExpect(jsonPath("$.data.brand").value("某某"));
    }

    @Test
    void listMissingBrand_returnsPendingProducts() throws Exception {
        ProductInfo product = new ProductInfo();
        product.setProductId("P1");
        product.setProductName("无牌商品");
        product.setProductDesc("描述");
        when(productInfoMapper.selectCount(any())).thenReturn(1);
        when(productInfoMapper.selectList(any())).thenReturn(List.of(product));
        ProductPropertyValue pv = new ProductPropertyValue();
        pv.setProductId("P1");
        pv.setPropertyName("规格");
        pv.setPropertyValue("500g");
        when(productPropertyValueMapper.selectList(any())).thenReturn(List.of(pv));

        mockMvc.perform(post("/internal/product/agent/listMissingBrand")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageNo\":1,\"pageSize\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(1))
                .andExpect(jsonPath("$.data.list[0].productId").value("P1"))
                .andExpect(jsonPath("$.data.list[0].propertyValues[0].propertyValue").value("500g"));

        verify(productInfoMapper).selectList(argThat(q -> Boolean.TRUE.equals(q.getBrandMissing())));
    }

    @Test
    void updateBrand_delegatesToService() throws Exception {
        mockMvc.perform(post("/internal/product/agent/updateBrand")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"P1\",\"brand\":\"Nike\",\"brandStatus\":1,\"source\":\"llm\"}"))
                .andExpect(status().isOk());

        verify(productInfoService).updateProductBrand("P1", "Nike", 1);
    }

    @Test
    void brands_returnsDistinctApprovedBrands() throws Exception {
        when(productInfoMapper.selectDistinctBrands()).thenReturn(List.of("Nike", "Adidas"));

        mockMvc.perform(post("/internal/product/agent/brands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value("Nike"))
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void categories_returnsIdNameParent() throws Exception {
        com.simlect.entity.po.SysCategory category = new com.simlect.entity.po.SysCategory();
        category.setCategoryId("C1");
        category.setCategoryName("零食");
        category.setpCategoryId("0");
        when(sysCategoryMapper.selectList(any())).thenReturn(List.of(category));

        mockMvc.perform(post("/internal/product/agent/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].categoryId").value("C1"))
                .andExpect(jsonPath("$.data[0].pCategoryId").value("0"));
    }
}
