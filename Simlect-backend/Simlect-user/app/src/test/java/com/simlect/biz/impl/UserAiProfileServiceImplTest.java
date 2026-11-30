package com.simlect.biz.impl;

import com.simlect.component.RedisComponent;
import com.simlect.entity.po.UserAiProfile;
import com.simlect.entity.query.UserAiProfileQuery;
import com.simlect.mappers.UserAiProfileMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAiProfileServiceImplTest {

    @Mock
    private UserAiProfileMapper<UserAiProfile, UserAiProfileQuery> userAiProfileMapper;
    @Mock
    private RedisComponent redisComponent;

    @InjectMocks
    private UserAiProfileServiceImpl userAiProfileService;

    @Test
    void getProfile_emptyUserId_returnsNull() {
        assertNull(userAiProfileService.getProfile(""));
        verifyNoInteractions(userAiProfileMapper);
    }

    @Test
    void saveProfile_truncatesTextAndReturnsSavedRow() {
        UserAiProfile profile = new UserAiProfile();
        profile.setUserId("U1");
        profile.setProfileJson("{}");
        profile.setProfileText("x".repeat(2500));
        UserAiProfile saved = new UserAiProfile();
        saved.setUserId("U1");
        when(userAiProfileMapper.selectByUserId("U1")).thenReturn(saved);

        UserAiProfile result = userAiProfileService.saveProfile(profile);

        assertEquals(2000, profile.getProfileText().length());
        verify(userAiProfileMapper).insertOrUpdateProfile(profile);
        assertEquals("U1", result.getUserId());
    }

    @Test
    void clearProfile_deletesDbRowAndCache() {
        userAiProfileService.clearProfile("U1");

        verify(userAiProfileMapper).deleteByUserId("U1");
        verify(redisComponent).deleteKey("mall:user:ai_profile:U1");
    }

    @Test
    void refreshProfile_invalidatesRefreshTimeAndCache() {
        UserAiProfile row = new UserAiProfile();
        row.setUserId("U1");
        when(userAiProfileMapper.selectByUserId("U1")).thenReturn(row);

        UserAiProfile result = userAiProfileService.refreshProfile("U1");

        verify(userAiProfileMapper).invalidateRefresh("U1");
        verify(redisComponent).deleteKey("mall:user:ai_profile:U1");
        assertEquals("U1", result.getUserId());
        verify(userAiProfileMapper, never()).insertOrUpdateProfile(any());
    }

    @Test
    void clearProfile_redisFailureNotPropagated() {
        doThrow(new RuntimeException("redis down")).when(redisComponent).deleteKey(any());

        userAiProfileService.clearProfile("U1");

        verify(userAiProfileMapper).deleteByUserId(eq("U1"));
    }
}
