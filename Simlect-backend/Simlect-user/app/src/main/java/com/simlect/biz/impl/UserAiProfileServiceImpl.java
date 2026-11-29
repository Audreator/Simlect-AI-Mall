package com.simlect.biz.impl;

import com.simlect.biz.UserAiProfileService;
import com.simlect.component.RedisComponent;
import com.simlect.entity.po.UserAiProfile;
import com.simlect.entity.query.UserAiProfileQuery;
import com.simlect.mappers.UserAiProfileMapper;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

@Service("userAiProfileService")
public class UserAiProfileServiceImpl implements UserAiProfileService {

    /** 与 Python user_profile_service 保持一致的缓存键前缀。 */
    private static final String PROFILE_CACHE_PREFIX = "mall:user:ai_profile:";
    private static final int PROFILE_TEXT_MAX_LEN = 2000;

    @Resource
    private UserAiProfileMapper<UserAiProfile, UserAiProfileQuery> userAiProfileMapper;
    @Resource
    private RedisComponent redisComponent;

    @Override
    public UserAiProfile getProfile(String userId) {
        if (StringTools.isEmpty(userId)) {
            return null;
        }
        return userAiProfileMapper.selectByUserId(userId);
    }

    @Override
    public UserAiProfile saveProfile(UserAiProfile profile) {
        if (profile == null || StringTools.isEmpty(profile.getUserId())) {
            return null;
        }
        String text = profile.getProfileText();
        if (text != null && text.length() > PROFILE_TEXT_MAX_LEN) {
            profile.setProfileText(text.substring(0, PROFILE_TEXT_MAX_LEN));
        }
        userAiProfileMapper.insertOrUpdateProfile(profile);
        return userAiProfileMapper.selectByUserId(profile.getUserId());
    }

    @Override
    public void clearProfile(String userId) {
        if (StringTools.isEmpty(userId)) {
            return;
        }
        userAiProfileMapper.deleteByUserId(userId);
        deleteCache(userId);
    }

    @Override
    public UserAiProfile refreshProfile(String userId) {
        if (StringTools.isEmpty(userId)) {
            return null;
        }
        userAiProfileMapper.invalidateRefresh(userId);
        deleteCache(userId);
        return userAiProfileMapper.selectByUserId(userId);
    }

    private void deleteCache(String userId) {
        try {
            redisComponent.deleteKey(PROFILE_CACHE_PREFIX + userId);
        } catch (Exception e) {
            // 缓存删除失败不影响画像清理/刷新标记，下次读写仍会回源 Java
        }
    }
}
