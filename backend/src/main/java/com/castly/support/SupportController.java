package com.castly.support;

import static com.castly.api.MarketplaceController.actor;
import com.castly.api.ActorDatabase;
import com.castly.trust.TrustAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/support")
@Validated
public class SupportController {
  private final ActorDatabase data;private final SupportService service;private final SupportSettings settings;private final TrustAccess access;private final PrivacyService privacy;
  public SupportController(ActorDatabase data,SupportService service,SupportSettings settings,TrustAccess access,PrivacyService privacy){this.data=data;this.service=service;this.settings=settings;this.access=access;this.privacy=privacy;}
  @GetMapping("/configuration") public Map<String,Object> configuration(){return Map.of("enabled",settings.enabled());}
  public record Reply(@NotNull UUID requestKey,@NotBlank @Size(max=4000) String body) {}
  @GetMapping("/cases") public Map<String,Object> cases(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit){
    settings.require();access.rate(actor(jwt),"support.read",120);return data.as(actor(jwt),db->service.ownerCases(db,after,limit));
  }
  @GetMapping("/cases/{id}") public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){
    settings.require();access.rate(actor(jwt),"support.read",120);return data.as(actor(jwt),db->service.ownerCase(db,id));
  }
  @GetMapping("/cases/{id}/messages") public Map<String,Object> messages(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestParam(name="before_at",defaultValue="9999-12-31T23:59:59Z") Instant beforeAt,@RequestParam(name="before_id",defaultValue="ffffffff-ffff-ffff-ffff-ffffffffffff") UUID beforeId,@RequestParam(defaultValue="50") @Min(1) @Max(50) int limit){
    settings.require();access.rate(actor(jwt),"support.read",120);return data.as(actor(jwt),db->{service.ownerCase(db,id);return service.messages(db,id,beforeAt,beforeId,limit);});
  }
  @PostMapping("/cases/{id}/messages") public Map<String,Object> reply(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody Reply input){
    settings.require();access.rate(actor(jwt),"support.reply",30);return data.as(actor(jwt),db->{service.ownerCase(db,id);return service.reply(db,id,input.requestKey(),input.body(),false);});
  }
  @PostMapping("/cases/{id}/read") public void read(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){
    settings.require();access.rate(actor(jwt),"support.read",120);data.as(actor(jwt),db->{service.ownerCase(db,id);service.read(db,id);return null;});
  }
  public record PrivacyRequest(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="REDACT_CASE_CONTENT|ACCESS_REVIEW") String kind){}
  @GetMapping("/cases/{id}/privacy") public java.util.List<Map<String,Object>> privacy(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){
    settings.require();access.rate(actor(jwt),"support.read",120);return data.as(actor(jwt),db->{service.ownerCase(db,id);return privacy.requests(db,id);});
  }
  @PostMapping("/cases/{id}/privacy") public Map<String,Object> requestPrivacy(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody PrivacyRequest input){
    settings.require();access.rate(actor(jwt),"support.privacy",5);return data.as(actor(jwt),db->{service.ownerCase(db,id);return privacy.request(db,id,input.kind(),input.requestKey());});
  }

}
