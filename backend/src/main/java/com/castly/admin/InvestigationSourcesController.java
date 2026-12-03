package com.castly.admin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController @Validated @RequestMapping("/api/v1/admin/operations/investigations/sources")
public class InvestigationSourcesController {
 private final AdminService admin;private final OperationsSettings settings;private final InvestigationSources sources;private final boolean enabled,verification,billing,enforcement;
 public InvestigationSourcesController(AdminService admin,OperationsSettings settings,InvestigationSources sources,@Value("${castly.admin.investigation-sources-enabled:false}") boolean enabled,@Value("${castly.trust.verification-enabled:false}") boolean verification,@Value("${castly.billing.operations-enabled:false}") boolean billing,@Value("${castly.admin.enforcement-enabled:false}") boolean enforcement){this.admin=admin;this.settings=settings;this.sources=sources;this.enabled=enabled;this.verification=verification;this.billing=billing;this.enforcement=enforcement;}
 private Set<InvestigationSources.Kind> enabled(){var kinds=EnumSet.allOf(InvestigationSources.Kind.class);if(!verification)kinds.remove(InvestigationSources.Kind.VERIFICATION_INCONSISTENCY);if(!billing)kinds.remove(InvestigationSources.Kind.BILLING_ANOMALY);if(!enforcement){kinds.remove(InvestigationSources.Kind.ACCOUNT_COMPROMISE);kinds.remove(InvestigationSources.Kind.RESTRICTION_HISTORY);}return kinds;}
 private InvestigationSources.Kind require(String name){settings.require(settings.operations()&&enabled);var kind=InvestigationSources.Kind.parse(name);settings.require(enabled().contains(kind));return kind;}
 @GetMapping("/{kind}") public Map<String,Object> list(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@RequestParam(defaultValue="") @Size(max=36) String after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,HttpServletRequest request){
  var source=require(kind);String cursor=after.isEmpty()?(source==InvestigationSources.Kind.ACCESS_DENIAL?"0":"00000000-0000-0000-0000-000000000000"):after;
  return admin.authorized(jwt,session,request,"trust.investigate","Review minimized independently authorized investigation source",true,db->sources.list(db,source,cursor,limit));
 }
 @GetMapping("/{kind}/{reference}") public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@PathVariable @Size(max=36) String reference,HttpServletRequest request){
  var source=require(kind);return admin.authorized(jwt,session,request,"trust.investigate","Review source provenance and independently authorized case references",true,db->sources.detail(db,source,reference));
 }
 @GetMapping("/{kind}/{reference}/related") public Map<String,Object> related(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@PathVariable @Size(max=36) String reference,HttpServletRequest request){
  var source=require(kind);return admin.authorized(jwt,session,request,"trust.investigate","Review bounded source-authorized correlation without subject identifiers",true,db->sources.related(db,source,reference,enabled()));
 }
}
