package com.castly.recovery;

import static com.castly.api.ActorDatabase.rows;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Safe status only; neither an administrator nor this API can execute maintenance. */
@Service
public final class RecoveryStatus {
 public Map<String,Object> report(JdbcClient db) {
  if(!db.sql("select private.admin_permission('operations.read')").query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operations permission required");
  var definitions=rows(db.sql("select family,version,source_scope,case when family='inventory_source' then 1 else 500 end as bound from recovery_private.definitions order by family limit 16"));
  var recent=rows(db.sql("select id,family,definition_version,state,dry_run,batches,differences,repaired_cells,created_at,updated_at,finished_at,error_code from recovery_private.runs order by updated_at desc,id desc limit 25"));
  return Map.of("definition_version","projection.recovery.v1","execution","RESTRICTED_COMMAND_ONLY_NO_SCHEDULE","scope","Bounded checkpointed recovery from retained canonical contribution facts. Read-only status; no execution through administrative credentials.","definitions",definitions,"runs",recent,"limitations",List.of("No successful run is inferred from an empty history. A dry run compares cells without writing projections.","SOURCE_CHANGED invalidates staging; restart rereads sources. Withdrawal/deletion follows the same fences and cannot resurrect a staged contribution.","Recovery does not recreate unknown historical raw events or turn source-linked analytics into anonymous data.","Canonical inventory source refresh is a separate one-account command; its dry run records scope only and does not establish source consistency."));
 }
}
