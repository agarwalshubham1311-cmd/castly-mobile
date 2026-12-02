package com.castly.support;

import com.castly.admin.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/operations/cases/{id}")
@Validated
public class AdminSupportController {
  private final AdminService admin;private final SupportService service;private final SupportSettings settings;
  public AdminSupportController(AdminService admin,SupportService service,SupportSettings settings){this.admin=admin;this.service=service;this.settings=settings;}
  public record Reply(@NotNull UUID requestKey,@NotBlank @Size(max=4000) String body,boolean informationRequest){}
  public record Owner(@NotNull UUID ownerId,@NotNull UUID requestKey){}
  public record Staff(@NotNull UUID staffId,boolean revoke,@NotNull UUID requestKey){}
  @GetMapping("/sla") public Map<String,Object> sla(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"support.read","Review internal support SLA and immutable clock history",false,db->service.sla(db,id));
  }
  @GetMapping("/messages") public Map<String,Object> messages(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@RequestParam(name="before_at",defaultValue="9999-12-31T23:59:59Z") Instant beforeAt,@RequestParam(name="before_id",defaultValue="ffffffff-ffff-ffff-ffff-ffffffffffff") UUID beforeId,@RequestParam(defaultValue="50") @Min(1) @Max(50) int limit,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"support.read","Review authorized case-scoped participant conversation",false,db->service.messages(db,id,beforeAt,beforeId,limit));
  }
  @PostMapping("/messages") public Map<String,Object> reply(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Reply input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"support.manage","Send human participant-visible support reply",true,db->service.reply(db,id,input.requestKey(),input.body(),input.informationRequest()));
  }
  @PostMapping("/owner") public Map<String,Object> owner(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Owner input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"support.manage","Designate reviewed related case owner without transferring history",true,db->service.designate(db,id,input.ownerId(),input.requestKey()));
  }
  @PostMapping("/staff") public Map<String,Object> staff(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Staff input,HttpServletRequest request){
    settings.require();return admin.authorized(jwt,session,request,"support.manage","Authorize or revoke explicit support case staff",true,db->service.staff(db,id,input.staffId(),input.revoke(),input.requestKey()));
  }
  @PostMapping("/read") public void read(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
    settings.require();admin.authorized(jwt,session,request,"support.read","Read authorized support conversation",false,db->{service.read(db,id);return null;});
  }

}
