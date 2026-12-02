package com.castly.support;

import static com.castly.api.ActorDatabase.*;
import com.castly.admin.AdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/operations/support-policy")
public class SupportPolicyController {
  private final AdminService admin;private final SupportSettings settings;
  public SupportPolicyController(AdminService admin,SupportSettings settings){this.admin=admin;this.settings=settings;}
  public record Policy(@Min(1) long version,@NotNull @Size(min=4,max=4) List<@NotNull @Min(1) @Max(31536000) Long> firstResponseSeconds,
      @NotNull @Size(min=4,max=4) List<@NotNull @Min(1) @Max(31536000) Long> resolutionSeconds,
      @Min(1) @Max(3650) int routineDays,@Min(1) @Max(3650) int investigationDays,@Min(1) @Max(3650) int evidenceDays,
      @Min(1) @Max(120) int analyticsMonths,@Min(1) @Max(168) int exportHours,@Min(1) @Max(20) int auditYears,@NotBlank @Size(min=3,max=1000) String reason){}
  @GetMapping public Map<String,Object> read(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.read","Review versioned local support and retention policy",false,db->one(db.sql("select * from support_private.policy_versions order by version desc limit 1")));
  }
  @PostMapping public Map<String,Object> append(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@Valid @RequestBody Policy input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"privacy.manage","Version approved local support and retention policy",true,db->{
      db.sql("select set_config('request.support.policy_version',:version,true)").param("version",Long.toString(input.version())).query().singleRow();
      return one(db.sql("insert into support_private.policy_versions(created_by,first_response_seconds,resolution_seconds,routine_days,investigation_days,evidence_days,analytics_months,export_hours,audit_years,reason) values(private.request_user_id(),array[:f0,:f1,:f2,:f3]::bigint[],array[:r0,:r1,:r2,:r3]::bigint[],:routine,:investigation,:evidence,:analytics,:exports,:audit,:reason) returning *")
        .param("f0",input.firstResponseSeconds().get(0)).param("f1",input.firstResponseSeconds().get(1)).param("f2",input.firstResponseSeconds().get(2)).param("f3",input.firstResponseSeconds().get(3))
        .param("r0",input.resolutionSeconds().get(0)).param("r1",input.resolutionSeconds().get(1)).param("r2",input.resolutionSeconds().get(2)).param("r3",input.resolutionSeconds().get(3))
        .param("routine",input.routineDays()).param("investigation",input.investigationDays()).param("evidence",input.evidenceDays()).param("analytics",input.analyticsMonths()).param("exports",input.exportHours()).param("audit",input.auditYears()).param("reason",input.reason().trim()));
    });
  }
}
