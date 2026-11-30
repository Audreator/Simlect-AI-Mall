package com.simlect.controller.internal;

import com.simlect.entity.po.UserSearchKeyword;
import com.simlect.entity.query.UserSearchKeywordQuery;
import com.simlect.mappers.UserSearchKeywordMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SearchAgentInternalControllerTest {

    @Mock
    private UserSearchKeywordMapper<UserSearchKeyword, UserSearchKeywordQuery> userSearchKeywordMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SearchAgentInternalController controller = new SearchAgentInternalController();
        ReflectionTestUtils.setField(controller, "userSearchKeywordMapper", userSearchKeywordMapper);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    private UserSearchKeyword keyword(String value, long time) {
        UserSearchKeyword row = new UserSearchKeyword();
        row.setUserId("U1");
        row.setKeyword(value);
        row.setSearchTime(new Date(time));
        return row;
    }

    @Test
    void recentKeywords_aggregatesByKeyword() throws Exception {
        when(userSearchKeywordMapper.selectList(any())).thenReturn(List.of(
                keyword("坚果", 1000L),
                keyword("零食", 2000L),
                keyword("坚果", 3000L)
        ));

        mockMvc.perform(post("/internal/search/agent/recentKeywords")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\",\"limit\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].keyword").value("坚果"))
                .andExpect(jsonPath("$.data[0].count").value(2))
                .andExpect(jsonPath("$.data[1].keyword").value("零食"))
                .andExpect(jsonPath("$.data[1].count").value(1));
    }

    @Test
    void recentKeywords_emptyUserId_returnsEmpty() throws Exception {
        mockMvc.perform(post("/internal/search/agent/recentKeywords")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        verifyNoInteractions(userSearchKeywordMapper);
    }
}
