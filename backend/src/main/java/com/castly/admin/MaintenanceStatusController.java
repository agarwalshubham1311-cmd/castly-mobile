package com.castly.admin;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.castly.retention.RetentionArchiveStatus;
import com.castly.recovery.RecoveryStatus;

/** Fixed read-only observations. Maintenance execution has no business API route. */
@RestController
@RequestMapping("/api/v1/admin/operations")
public class MaintenanceStatusController {
 private final AdminService admin;private final OperationsSettings settings;
 private final RecoveryStatus recovery;private final RetentionArchiveStatus archive;
 public MaintenanceStatusController(AdminService admin,OperationsSettings settings,RecoveryStatus recovery,RetentionArchiveStatus archive){this.admin=admin;this.settings=settings;this.recovery=recovery;this.archive=archive;}
 @GetMapping("/recovery-status")
 public Map<String,Object> recovery(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"operations.read","Review minimized projection recovery observations",false,recovery::report);
 }
 @GetMapping("/archive-status")
 public Map<String,Object> archive(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"privacy.read","Review minimized retention and archive observations",false,archive::report);
 }
}
