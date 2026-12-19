package com.omcryfio.admin;

import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.omcryfio.security.admin.AdminCaller;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/whoami")
public class AdminWhoamiController {
    private final AdminKeyVerifier adminKeyVerifier;

    @GetMapping
    public ResponseEntity<ApiResponse<WhoamiResponse>> whoami(HttpServletRequest request){
        AdminCaller caller = adminKeyVerifier.requireScope(request,null);
        List<String> scopes = caller.scopes().stream().map(Enum::name).sorted().toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_KEY_IDENTIFIED",
                        "Admin key identified",
                        new WhoamiResponse(
                                caller.keyName(),
                                scopes,
                                caller.actingUser()
                        )
                ));
    }

    public record WhoamiResponse(
            String keyname,
            List<String> scopes,
            String actingUser
    ){}
}
