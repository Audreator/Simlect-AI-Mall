package com.simlect.mappers;

import org.apache.ibatis.annotations.Param;

public interface UserAiProfileMapper<T, P> extends BaseMapper<T, P> {

    T selectByUserId(@Param("userId") String userId);

    /** 新增或覆盖画像：版本号自增、刷新时间与更新时间取当前时间。 */
    Integer insertOrUpdateProfile(@Param("bean") T bean);

    Integer deleteByUserId(@Param("userId") String userId);

    /** 仅将 last_refresh_time 置空，使下一次会话触发懒刷新。 */
    Integer invalidateRefresh(@Param("userId") String userId);
}
