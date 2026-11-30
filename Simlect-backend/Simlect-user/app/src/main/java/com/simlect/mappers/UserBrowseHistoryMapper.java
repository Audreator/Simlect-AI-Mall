package com.simlect.mappers;

import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface UserBrowseHistoryMapper<T,P> extends BaseMapper<T,P> {

	Integer updateByHistoryId(@Param("bean") T t, @Param("historyId") Long historyId);
	Integer deleteByHistoryId(@Param("historyId") Long historyId);
	T selectByHistoryId(@Param("historyId") Long historyId);

	/** 浏览计数原子累加：同一用户+商品命中唯一键时 browse_count+1 并刷新时间。 */
	Integer recordBrowseUpsert(@Param("userId") String userId,
							   @Param("productId") String productId,
							   @Param("browseTime") Date browseTime);

	/** 画像源数据：按浏览次数、最近浏览时间取 Top N。 */
	List<T> selectTopByUserId(@Param("userId") String userId, @Param("limit") int limit);

}
