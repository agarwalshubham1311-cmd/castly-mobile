package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import com.castly.trust.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Adapter only: original trust services, roster, consent, storage and state machines remain authoritative. */
@RestController
@RequestMapping("/api/v1/admin/operations/review")
public class OperationsTrustController {
 private final AdminService admin;private final OperationsSettings settings;private final DisputeService disputes;private final EvidenceService evidence;private final SafetyService safety;
 public OperationsTrustController(AdminService admin,OperationsSettings settings,DisputeService disputes,EvidenceService evidence,SafetyService safety){this.admin=admin;this.settings=settings;this.disputes=disputes;this.evidence=evidence;this.safety=safety;}
 @GetMapping("/dispute/{id}")
 public Map<String,Object> dispute(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"bookings.manage","Review private dispute statements and evidence",true,db->{disputes.requireEnabled();TrustAccess.reviewer(db,"disputes");return disputes.details(UUID.fromString(jwt.getSubject()),id);});
 }
 public record DisputeDecision(@NotBlank @Pattern(regexp="OPEN|UNDER_REVIEW|RESOLVED|APPEALED|ESCALATED|FINAL_RESOLVED") String expectedStatus,@NotBlank @Pattern(regexp="UNDER_REVIEW|RESOLVED|ESCALATED|FINAL_RESOLVED") String status,@NotBlank @Size(min=3,max=1000) String reason){}
 @PostMapping("/dispute/{id}/decision")
 public Map<String,Object> decideDispute(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody DisputeDecision input,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"bookings.manage","Review existing dispute decision",true,db->{disputes.requireEnabled();TrustAccess.reviewer(db,"disputes");var current=one(db.sql("select id,status from public.booking_disputes where id=:id for update").param("id",id));if(!input.expectedStatus().equals(current.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Dispute changed; reload");return disputes.decide(UUID.fromString(jwt.getSubject()),id,input.status(),input.reason());});
 }
 @PostMapping("/dispute/{id}/evidence/{evidenceId}/preview")
 public Map<String,Object> preview(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@PathVariable UUID evidenceId,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"bookings.manage","Authorize short-lived private dispute evidence preview",true,db->{disputes.requireEnabled();TrustAccess.reviewer(db,"disputes");return evidence.signed(UUID.fromString(jwt.getSubject()),jwt.getTokenValue(),id,evidenceId);});
 }
 @GetMapping("/report/{id}")
 public Map<String,Object> report(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"reports.review","Review roster-protected moderation statement",true,db->{safety.requireEnabled();TrustAccess.reviewer(db,"moderation");return Map.of("report",one(db.sql("select id,target_kind,target_id,category,description,status,created_at from public.safety_reports where id=:id").param("id",id)),"decisions",rows(db.sql("select id,decision,reason,created_at from public.moderation_actions where report_id=:id order by created_at,id limit 50").param("id",id)));});
 }
 public record ReportDecision(@NotBlank @Pattern(regexp="dismissed|warning|review_hidden") String decision,@NotBlank @Size(min=3,max=1000) String reason){}
 @PostMapping("/report/{id}/decision")
 public Map<String,Object> decideReport(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody ReportDecision input,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,"moderation.action","Review existing moderation decision",true,db->{TrustAccess.reviewer(db,"moderation");return safety.decide(UUID.fromString(jwt.getSubject()),id,input.decision(),input.reason());});
 }
}
