package com.ghostchu.btn.sparkle.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AdminUserApplicationControllerTest {
    private final IUserappService apps = mock(IUserappService.class);
    private final AdminUserApplicationController controller =
            new AdminUserApplicationController(apps, mock(IUserService.class), null);

    @Test
    void numericKeywordAlsoMatchesPrimaryKeyWithinOwnerFilter() {
        controller.list(1, 20, " 9007199254740993 ", 42L, null, null);
        ArgumentCaptor<QueryWrapper<Userapp>> filters = ArgumentCaptor.captor();
        verify(apps).page(any(), filters.capture());
        QueryWrapper<Userapp> query = filters.getValue();
        assertThat(query.getSqlSegment()).contains("app_id LIKE", "comment LIKE", "installation_id LIKE",
                "OR id =", ") AND owner =");
        assertThat(query.getParamNameValuePairs().values()).contains(9007199254740993L, "%9007199254740993%", 42L);
    }

    @Test
    void oversizedKeywordStillUsesTextSearchWhenSortedByBanCount() {
        controller.list(1, 20, "9223372036854775808", null, null, 7);
        ArgumentCaptor<QueryWrapper<Userapp>> filters = ArgumentCaptor.captor();
        verify(apps).pageByBanCount(any(), filters.capture(), any(), any());
        QueryWrapper<Userapp> query = filters.getValue();
        assertThat(query.getSqlSegment()).contains("app_id LIKE", "comment LIKE", "installation_id LIKE")
                .doesNotContain("OR id =");
        assertThat(query.getParamNameValuePairs().values()).containsOnly("%9223372036854775808%");
    }
}
