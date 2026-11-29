package com.simlect.biz;

import com.simlect.entity.po.UserAiProfile;

public interface UserAiProfileService {

    UserAiProfile getProfile(String userId);

    UserAiProfile saveProfile(UserAiProfile profile);

    void clearProfile(String userId);

    /** 清空 Redis 缓存并标记画像过期，下一次会话触发懒刷新。 */
    UserAiProfile refreshProfile(String userId);
}
