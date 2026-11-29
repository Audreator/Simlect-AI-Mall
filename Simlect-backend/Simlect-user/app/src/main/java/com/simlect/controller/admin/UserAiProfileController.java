package com.simlect.controller.admin;

import com.simlect.biz.UserAiProfileService;
import com.simlect.entity.po.UserAiProfile;
import com.simlect.entity.vo.ResponseVO;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端用户 AI 画像查看 / 刷新 / 清空。
 * <p>刷新只清空缓存并标记过期，真正重新抽取由 Python Agent 在下次会话懒刷新时执行。</p>
 */
@RestController
@RequestMapping("/admin/user/aiProfile")
public class UserAiProfileController extends ABaseController {

    @Resource
    private UserAiProfileService userAiProfileService;

    @PostMapping("/get")
    public ResponseVO<UserAiProfile> get(String userId) {
        return getSuccessResponseVO(userAiProfileService.getProfile(userId));
    }

    @PostMapping("/refresh")
    public ResponseVO<UserAiProfile> refresh(String userId) {
        return getSuccessResponseVO(userAiProfileService.refreshProfile(userId));
    }

    @PostMapping("/clear")
    public ResponseVO<Void> clear(String userId) {
        userAiProfileService.clearProfile(userId);
        return getSuccessResponseVO(null);
    }
}
