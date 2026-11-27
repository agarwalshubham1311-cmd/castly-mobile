package com.castly.admin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import static com.castly.api.ActorDatabase.*;
@RestController
@RequestMapping("/api/v1/admin/analytics")
public class AnalyticsController {
 private final AdminService admin;private final AnalyticsService analytics;private final OperationsSettings settings;
 public AnalyticsController(AdminService admin,AnalyticsService analytics,OperationsSettings settings){this.admin=admin;this.analytics=analytics;this.settings=settings;}
 @GetMapping("/{report}")
 public Map<String,Object> report(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String report,@RequestParam LocalDate from,@RequestParam LocalDate until,HttpServletRequest request){
  settings.require(settings.analytics());return admin.authorized(jwt,session,request,AnalyticsService.permission(report),"Review aggregate analytics",false,db->analytics.report(db,report,new AnalyticsService.Period(from,until)));
 }
 public record Export(@NotNull LocalDate from,@NotNull LocalDate until){}
 @PostMapping("/{report}/export")
 public Map<String,Object> export(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String report,@Valid @RequestBody Export body,HttpServletRequest request){
  settings.require(settings.analytics()&&settings.exports());
  return admin.authorized(jwt,session,request,"reports.export","Export minimized aggregate report",true,db->{
   if(!db.sql("select private.admin_permission(:p)").param("p",AnalyticsService.permission(report)).query(Boolean.class).single()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
   return analytics.export(db,report,new AnalyticsService.Period(body.from(),body.until()));
  });
 }
 @GetMapping("/exports/history")
 public List<Map<String,Object>> history(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
  settings.require(settings.analytics()&&settings.exports());return admin.authorized(jwt,session,request,"reports.export","Review own export history",false,db->rows(db.sql("select id,report,from_day,until_day,row_count,created_at,expires_at from admin_private.report_exports order by created_at desc,id limit 50")));
 }
}
