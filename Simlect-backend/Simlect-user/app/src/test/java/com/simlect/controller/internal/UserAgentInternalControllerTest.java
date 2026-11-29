package com.simlect.controller.internal;

import com.simlect.api.CouponProfileFeignClient;
import com.simlect.api.SearchProfileFeignClient;
import com.simlect.api.support.ProductFeignSupport;
import com.simlect.api.vo.SignDataVO;
import com.simlect.biz.SignService;
import com.simlect.biz.SignSummaryService;
import com.simlect.biz.UserAddressService;
import com.simlect.biz.UserAiProfileService;
import com.simlect.biz.UserInfoService;
import com.simlect.biz.UserMemberProfileService;
import com.simlect.entity.po.UserAddress;
import com.simlect.entity.po.UserAiProfile;
import com.simlect.entity.po.UserBrowseHistory;
import com.simlect.entity.query.UserAddressQuery;
import com.simlect.entity.query.UserBrowseHistoryQuery;
import com.simlect.entity.query.UserProductFavoriteQuery;
import com.simlect.entity.po.UserProductFavorite;
import com.simlect.mappers.SignSupplementUsedMapper;
import com.simlect.mappers.UserBrowseHistoryMapper;
import com.simlect.mappers.UserProductFavoriteMapper;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserAgentInternalControllerTest {

    @Mock
    private UserBrowseHistoryMapper<UserBrowseHistory, UserBrowseHistoryQuery> userBrowseHistoryMapper;
    @Mock
    private UserProductFavoriteMapper<UserProductFavorite, UserProductFavoriteQuery> userProductFavoriteMapper;
    @Mock
    private UserInfoService userInfoService;
    @Mock
    private UserMemberProfileService userMemberProfileService;
    @Mock
    private UserAddressService userAddressService;
    @Mock
    private UserAiProfileService userAiProfileService;
    @Mock
    private SignService signService;
    @Mock
    private SignSummaryService signSummaryService;
    @Mock
    private SignSupplementUsedMapper signSupplementUsedMapper;
    @Mock
    private ProductFeignSupport productFeignSupport;
    @Mock
    private SearchProfileFeignClient searchProfileFeignClient;
    @Mock
    private CouponProfileFeignClient couponProfileFeignClient;

    @InjectMocks
    private UserAgentInternalController userAgentInternalController;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(userAgentInternalController).build();
    }

    @Test
    void addressList_onlyQueriesCurrentUser() throws Exception {
        UserAddress address = new UserAddress();
        address.setAddressId("A1");
        address.setUserId("U1");
        address.setAddressee("张三");
        address.setPhone("13800000000");
        address.setAddress("上海市");
        address.setDefaultType(1);
        when(userAddressService.findListByParam(any())).thenReturn(List.of(address));

        mockMvc.perform(post("/internal/user/agent/address/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].addressId").value("A1"))
                .andExpect(jsonPath("$.data[0].defaultType").value(1));

        verify(userAddressService).findListByParam(argThat((UserAddressQuery q) -> "U1".equals(q.getUserId())));
        verify(userAddressService, never()).findListByParam(argThat(
                (UserAddressQuery q) -> !"U1".equals(q.getUserId())));
    }

    @Test
    void addressList_emptyUserId_returnsEmptyWithoutQuery() throws Exception {
        mockMvc.perform(post("/internal/user/agent/address/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        verifyNoInteractions(userAddressService);
    }

    @Test
    void getProfile_returnsStoredRecord() throws Exception {
        UserAiProfile profile = new UserAiProfile();
        profile.setUserId("U1");
        profile.setProfileText("价格敏感");
        when(userAiProfileService.getProfile("U1")).thenReturn(profile);

        mockMvc.perform(post("/internal/user/agent/profile/get")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profileText").value("价格敏感"));
    }

    @Test
    void saveProfile_emptyJson_ignored() throws Exception {
        mockMvc.perform(post("/internal/user/agent/profile/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\",\"profileJson\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        verifyNoInteractions(userAiProfileService);
    }

    @Test
    void signStatus_marksTodaySigned() throws Exception {
        SignDataVO data = new SignDataVO();
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        data.setSignDays(List.of(today));
        data.setContinuousDays(2);
        data.setTotalSignDays(3);
        when(signService.getSignCalendar(eq("U1"), any())).thenReturn(data);
        when(signSupplementUsedMapper.countByUserId("U1")).thenReturn(1);

        mockMvc.perform(post("/internal/user/agent/signStatus")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todaySigned").value(true))
                .andExpect(jsonPath("$.data.supplementUsed").value(1));
    }
}
