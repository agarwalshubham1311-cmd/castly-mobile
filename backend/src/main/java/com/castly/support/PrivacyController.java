package com.castly.support;

import com.castly.admin.AdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/operations/privacy")
@Validated
public class PrivacyController {
  private final AdminService admin;private final SupportSettings settings;private final PrivacyService privacy;
  public PrivacyController(AdminService admin,SupportSettings settings,PrivacyService privacy){this.admin=admin;this.settings=settings;this.privacy=privacy;}
  public record Reason(@NotNull UUID requestKey,@NotBlank @Size(min=3,max=1000) String reason){}
  public record Decision(@NotNull UUID requestKey,boolean approved,@NotBlank @Pattern(regexp="APPROVED_CONTENT_ERASURE|ACCESS_PROVIDED|LEGAL_HOLD|ACTIVE_CASE|SOURCE_OBLIGATION|DECLINED_PERMISSION") String code){}
  @GetMapping("/cases/{id}") public Map<String,Object> holds(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.read","Review case privacy requests and independently released holds",true,db->privacy.holds(db,id));
  }
  @PostMapping("/cases/{id}/holds") public Map<String,Object> hold(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Reason input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.manage","Create case legal hold",true,db->privacy.hold(db,id,input.reason(),input.requestKey()));
  }
  @PostMapping("/holds/{id}/release") public Map<String,Object> release(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Reason input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.manage","Independently release case legal hold",true,db->privacy.release(db,id,input.reason(),input.requestKey()));
  }
  @PostMapping("/requests/{id}/decision") public Map<String,Object> decide(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Decision input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.manage","Independently review case privacy request",true,db->privacy.decide(db,id,input.approved(),input.code(),input.requestKey()));
  }
  @GetMapping("/runs") public List<Map<String,Object>> runs(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.read","Review minimized retention command outcomes",true,privacy::runs);
  }
  @GetMapping("/dry-run") public Map<String,Object> dryRun(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.read","Observe bounded retention eligibility without deleting data",true,db->Map.of("items",privacy.dryRun(db,after,limit),"limit",limit,"scope","Bounded eligibility snapshot; retention worker is separately disabled by default. No deletion, redaction or source content is returned."));
  }
}
