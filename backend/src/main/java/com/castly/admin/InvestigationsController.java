package com.castly.admin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import static com.castly.api.ActorDatabase.*;

/** Manual review of existing reported allegations; no scores, surveillance or automatic penalties. */
@RestController
@Validated
@RequestMapping("/api/v1/admin/operations/investigations")
public class InvestigationsController {
 private final AdminService admin;private final OperationsService operations;private final OperationsSettings settings;
 public InvestigationsController(AdminService admin,OperationsService operations,OperationsSettings settings){this.admin=admin;this.operations=operations;this.settings=settings;}
 @GetMapping
 public OperationsService.Page list(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,@RequestParam(defaultValue="") @Size(max=40) String status,HttpServletRequest request){settings.require(settings.operations());return admin.authorized(jwt,session,request,"trust.investigate","Review reported allegations",false,db->operations.cases(db,after,limit,status,true));}
 @GetMapping("/{id}")
 public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){settings.require(settings.operations());return admin.authorized(jwt,session,request,"trust.investigate","Review confidential investigation",false,db->{one(db.sql("select id from admin_private.support_cases where id=:id and category='investigation'").param("id",id));return operations.caseDetail(db,id);});}
 @PostMapping
 public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@Valid @RequestBody Input input,HttpServletRequest request){settings.require(settings.operations());return admin.authorized(jwt,session,request,"trust.investigate","Open manual investigation of reported allegation",true,db->operations.createCase(db,new OperationsService.CaseInput(input.requestKey(),"investigation",input.reportId(),input.priority())));}
 public record Input(@NotNull UUID requestKey,@NotNull UUID reportId,@NotNull @Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority){}
 @PatchMapping("/{id}")
 public Map<String,Object> change(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody OperationsService.CaseChange input,HttpServletRequest request){settings.require(settings.operations());return admin.authorized(jwt,session,request,"trust.investigate","Change manual investigation assignment or state",true,db->{one(db.sql("select id from admin_private.support_cases where id=:id and category='investigation'").param("id",id));return operations.changeCase(db,id,input);});}
 @PostMapping("/{id}/notes")
 public Map<String,Object> note(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody OperationsController.Note input,HttpServletRequest request){settings.require(settings.operations());return admin.authorized(jwt,session,request,"trust.investigate","Append confidential investigation note",true,db->{one(db.sql("select id from admin_private.support_cases where id=:id and category='investigation'").param("id",id));return operations.appendNote(db,id,input.requestKey(),input.note());});}
}
