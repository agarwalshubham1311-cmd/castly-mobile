package com.castly.admin;

import com.castly.trust.TrustAccess;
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
@Validated
@RequestMapping("/api/v1/admin/operations/review/queue")
public class ReviewQueueController {
 private final AdminService admin;private final OperationsSettings settings;private final ReviewQueueService reviews;private final OperationsService operations;
 public ReviewQueueController(AdminService admin,OperationsSettings settings,ReviewQueueService reviews,OperationsService operations){this.admin=admin;this.settings=settings;this.reviews=reviews;this.operations=operations;}
 @GetMapping("/{kind}") public Map<String,Object> list(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,
   @RequestParam(name="severity_rank",defaultValue="0") @Min(0) @Max(4) int severityRank,@RequestParam(name="priority_rank",defaultValue="0") @Min(0) @Max(3) int priorityRank,@RequestParam(defaultValue="1970-01-01T00:00:00Z") Instant created,
   @RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,
   @RequestParam(defaultValue="") @Pattern(regexp="|LOW|MEDIUM|HIGH|CRITICAL") String severity,@RequestParam(defaultValue="") @Size(max=40) String status,@RequestParam(defaultValue="false") boolean unassigned,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,ReviewQueueService.permission(kind),"Review bounded source-roster queue",false,db->{TrustAccess.reviewer(db,ReviewQueueService.scope(kind));return reviews.list(db,kind,severityRank,priorityRank,created,after,limit,severity,status,unassigned);});
 }
 @GetMapping("/{kind}/{id}") public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@PathVariable UUID id,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,ReviewQueueService.permission(kind),"Review minimized assignment history",false,db->{TrustAccess.reviewer(db,ReviewQueueService.scope(kind));return reviews.detail(db,kind,id);});
 }
 public record Change(@Min(1) long version,UUID assignedTo,@NotBlank @Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority,@NotBlank @Pattern(regexp="LOW|MEDIUM|HIGH|CRITICAL") String severity,@NotNull UUID caseId,@NotNull UUID requestKey,@NotBlank @Size(min=3,max=2000) String reason){}
 @PatchMapping("/{kind}/{id}") public Map<String,Object> change(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@PathVariable UUID id,@Valid @RequestBody Change input,HttpServletRequest request){
  settings.require(settings.operations());return admin.authorized(jwt,session,request,ReviewQueueService.permission(kind),"Coordinate source review without changing its outcome",true,db->{TrustAccess.reviewer(db,ReviewQueueService.scope(kind));return reviews.change(db,kind,id,input.version(),input.assignedTo(),input.priority(),input.severity(),input.caseId(),input.requestKey(),input.reason(),operations);});
 }
}
