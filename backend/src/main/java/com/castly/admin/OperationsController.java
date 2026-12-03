package com.castly.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import static com.castly.api.ActorDatabase.*;

@RestController
@RequestMapping("/api/v1/admin/operations")
@Validated
public class OperationsController {
  private final AdminService admin;
  private final OperationsService operations;
  private final OperationsSettings settings;
  @org.springframework.beans.factory.annotation.Autowired private io.micrometer.core.instrument.MeterRegistry meters;
  public OperationsController(AdminService admin,OperationsService operations,OperationsSettings settings){this.admin=admin;this.operations=operations;this.settings=settings;}
  @GetMapping("/directory/{kind}")
  public OperationsService.Page directory(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,
    @RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,
    @RequestParam(defaultValue="") @Size(max=60) String status,@RequestParam(defaultValue="") @Size(max=80) String category,
    @RequestParam(required=false) UUID reference,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate until,@RequestParam(required=false) LocalDate scheduled,@RequestParam(defaultValue="") @Size(max=40) String cancellationCode,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,OperationsService.permission(kind),"Review minimized operations directory",false,db->operations.directory(db,kind,after,limit,status,category,reference,from,until,scheduled,cancellationCode));
  }
  @GetMapping("/directory/{kind}/{id}")
  public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable String kind,@PathVariable UUID id,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,OperationsService.permission(kind),"Review operations detail",false,db->operations.detail(db,kind,id));
  }
  @GetMapping("/cases")
  public OperationsService.Page cases(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,
    @RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,
    @RequestParam(defaultValue="") @Size(max=40) String status,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"support.read","Review support cases",false,db->operations.cases(db,after,limit,status));
  }
  @GetMapping("/cases/{id}")
  public Map<String,Object> caseDetail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"support.read","Review confidential support case",false,db->operations.caseDetail(db,id));
  }
  @PostMapping("/cases")
  public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@Valid @RequestBody OperationsService.CaseInput input,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"support.manage","Create operational support case",true,db->operations.createCase(db,input));
  }
  @PatchMapping("/cases/{id}")
  public Map<String,Object> change(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody OperationsService.CaseChange input,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"support.manage","Change operational case state or assignment",true,db->operations.changeCase(db,id,input));
  }
  public record Note(@NotNull UUID requestKey,@NotBlank @Size(min=3,max=2000) String note){}
  @PostMapping("/cases/{id}/notes")
  public Map<String,Object> note(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Note input,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"support.manage","Append confidential investigation note",true,
      db->operations.appendNote(db,id,input.requestKey(),input.note()));
  }

  @GetMapping("/summary")
  public List<Map<String,Object>> summary(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"operations.read","Review permission-filtered live operational counters",false,db->rows(db.sql("select kind,status,value,updated_at from admin_private.ops_totals where kind in('booking','dispute','report','case','subscription','grant','investigation') order by kind,status limit 100")));
  }
  @GetMapping("/health")
  public Map<String,Object> health(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"operations.read","Review safe application health",false,db->{
      db.sql("select 1").query(Integer.class).single();
      var result=new LinkedHashMap<String,Object>();result.put("api","UP");result.put("database","UP");result.put("observed_at",java.time.Instant.now());
      result.put("queue_states",rows(db.sql("select state,channel,value,updated_at from operations_private.queue_counts order by state,channel limit 16")));
      result.put("queue_scope","Current retained jobs by state; retry is queued with attempts>0; empty projection means no retained jobs, not delivery success");
      long count=0,errors=0;double totalMillis=0;
      for(var timer:meters.find("http.server.requests").timers()){count+=timer.count();totalMillis+=timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);String code=timer.getId().getTag("status");if(code!=null&&code.startsWith("5"))errors+=timer.count();}
      result.put("http_requests",count==0?"UNAVAILABLE: no completed observations":Long.toString(count));
      result.put("http_server_errors",count==0?"UNAVAILABLE":Long.toString(errors));
      result.put("http_mean_latency_ms",count==0?"UNAVAILABLE":Double.toString(totalMillis/count));
      result.put("http_scope","Micrometer process-lifetime observations, not persisted cross-replica SLOs or latency percentiles");
      result.put("oldest_pending",rows(db.sql("select state,channel,greatest(0,extract(epoch from(clock_timestamp()-created_at))) as age_seconds,updated_at from operations_private.queue_times where state in('queued','retry','sending','ticket') order by created_at,id limit 1")));
      result.put("oldest_pending_scope","Oldest currently retained pending source job; an empty result means no pending jobs, not delivery success. Transaction-maintained across replicas.");
      result.put("scheduler_failures",rows(db.sql("select day,operation,code,value,updated_at from operations_private.failure_counts where day>=current_date-30 order by day desc,operation,code limit 372")));
      result.put("scheduler_failure_scope","Durable observed failures only after telemetry installation and while database writes are available; a database outage cannot prove zero failures. No cross-replica uptime guarantee.");
      result.put("sla","Versioned internal support targets; authorized case-level drill-down preserves pauses, critical monitoring and recorded breaches.");return result;
    });
  }
  @GetMapping("/workload")
  public Map<String,Object> workload(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,HttpServletRequest request){
    settings.require(settings.operations());
    return admin.authorized(jwt,session,request,"operations.read","Review bounded upcoming bookings and unassigned support",false,operations::workload);
  }
}
