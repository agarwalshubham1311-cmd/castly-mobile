package com.castly.admin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.castly.admin.ReportTemplateDefinitions.*;

@RestController @Validated @RequestMapping("/api/v1/admin/report-templates")
public class ReportTemplatesController {
 private final AdminService admin;private final ReportTemplates reports;private final OperationsSettings settings;private final boolean enabled;
 public ReportTemplatesController(AdminService admin,ReportTemplates reports,OperationsSettings settings,@Value("${castly.admin.report-templates-enabled:false}") boolean enabled){this.admin=admin;this.reports=reports;this.settings=settings;this.enabled=enabled;}
 private Definition require(String id){settings.require(enabled&&settings.analytics());var d=ReportTemplateDefinitions.get(id);if(d.mode()==Mode.HEALTH)settings.require(settings.operations());return d;}
 @GetMapping public Map<String,Object> catalog(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
  settings.require(enabled&&settings.analytics());return admin.authorized(jwt,session,request,null,"Review permission-filtered dedicated report definitions",false,db->{
   var items=new ArrayList<Definition>();for(var d:ReportTemplateDefinitions.all())if((d.mode()!=Mode.HEALTH||settings.operations())&&db.sql("select private.admin_permission(:permission)").param("permission",d.permission()).query(Boolean.class).single())items.add(d);
   return Map.of("schema_version","castly.report-templates.v1","items",items,"maximum_rows",1000,"maximum_response_bytes",240000,"note","Each definition has explicit sources, dates, columns, availability and filters. Review source limitations before using figures.");
  });
 }
 @GetMapping("/{id}") public Map<String,Object> report(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String id,@RequestParam LocalDate from,@RequestParam LocalDate until,@RequestParam(defaultValue="") @Size(max=40) String status,@RequestParam(defaultValue="") @Size(max=30) String classification,HttpServletRequest request){
  var d=require(id);return admin.authorized(jwt,session,request,d.permission(),"Review minimized dedicated report snapshot",false,db->reports.render(db,d,new ReportTemplates.Filters(from,until,status,classification)));
 }
 public record Export(@NotNull LocalDate from,@NotNull LocalDate until,@Size(max=40) String status,@Size(max=30) String classification){}
 @PostMapping("/{id}/export") public Map<String,Object> export(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String id,@Valid @RequestBody Export input,HttpServletRequest request){
  var d=require(id);settings.require(settings.exports());return admin.authorized(jwt,session,request,"reports.export","Export dedicated aggregate report under source permission",true,db->{
   if(!db.sql("select private.admin_permission(:permission)").param("permission",d.permission()).query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Report read and export permission are both required");
   return reports.export(db,d,new ReportTemplates.Filters(input.from(),input.until(),input.status(),input.classification()));
  });
 }
}
