package com.ghostchu.btn.sparkle.controller.ui;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.dto.SubmissionModels.SubmissionRecord;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SubmissionService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubmissionControllerTest {
    @Test
    void requiresAuthenticationAndUsesPrincipalOwner() {
        SubmissionService service = mock(SubmissionService.class);
        SubmissionController controller = new SubmissionController(service);
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> controller.query(null, "bans", 3, 1, 20)).getStatusCode().value());
        verifyNoInteractions(service);
        SparkleUserDetails principal = mock(SparkleUserDetails.class);
        when(principal.getUserId()).thenReturn(42L);
        var source = new Page<SubmissionRecord>(1, 20, 27);
        when(service.query(42L, "clients", 3, 1, 20)).thenReturn(source);
        var response = controller.query(principal, "clients", 3, 1, 20);
        var json = new ObjectMapper();
        var expected = json.valueToTree(source);
        var actual = json.valueToTree(response);
        assertEquals(expected, actual);
        verify(service).query(42L, "clients", 3, 1, 20);
    }
}
