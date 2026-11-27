// Local disposable synthetic benchmark only. Never accepts a hosted URL.
const {spawnSync}=require('node:child_process');const fs=require('node:fs');const path=require('node:path');
const {waitForPostgres}=require('../backend/scripts/postgres-readiness.cjs');
const container='castly-m734-benchmark-db';const database='castly_m734_benchmark_test';
function docker(args,input){const r=spawnSync('docker',args,{input,encoding:'utf8',maxBuffer:16*1024*1024});if(r.status!==0)throw new Error(r.stderr||'Local Docker command failed');return r.stdout.trim();}
try{docker(['inspect',container]);docker(['start',container]);}catch{docker(['run','--name',container,'-e','POSTGRES_PASSWORD=synthetic-local-only','-d','postgres:17-alpine']);}
waitForPostgres(docker,container);
function sql(query,db=database){return docker(['exec','-i',container,'psql','-X','-qAt','-U','postgres','-d',db,'-v','ON_ERROR_STOP=1'],query);}
sql(`drop database if exists ${database};create database ${database};`,'postgres');
sql(fs.readFileSync('supabase/tests/bootstrap-local.sql','utf8'));
for(const name of fs.readdirSync('supabase/migrations').sort())sql(fs.readFileSync(path.join('supabase/migrations',name),'utf8'));
const admin='75000000-0000-0000-0000-000000000031',auth='75000000-0000-0000-0000-000000000099';
sql(`insert into auth.users(id) values('${admin}');set castly.admin_bootstrap_reviewed='M7.1-owner-approved';insert into admin_private.principals(user_id,roles,state) values('${admin}',array['SUPER_ADMIN'],'active');`);
const output='artifacts/phase7/m73-m74/performance';fs.mkdirSync(output,{recursive:true});
const tiers=(process.env.CASTLY_BENCHMARK_TIERS||'10000,100000,1000000').split(',').map(Number);
if(tiers.some(v=>![10000,100000,1000000].includes(v)))throw new Error('Only reviewed bounded dataset tiers are allowed');
let previous=0;const results=[];
fs.writeFileSync(`${output}/schema-hashes.json`,JSON.stringify(Object.fromEntries(fs.readdirSync('supabase/migrations').sort().map(name=>[name,require('node:crypto').createHash('sha256').update(fs.readFileSync(path.join('supabase/migrations',name))).digest('hex')])),null,2)+'\n');
for(const count of tiers){
 const start=performance.now();
 // Batch transactions avoid an unbounded single transaction/backfill; no real personal data.
 for(let n=previous+1;n<=count;n+=1000){const last=Math.min(count,n+999);sql(`insert into auth.users(id,raw_user_meta_data) select ('76000000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,jsonb_build_object('display_name','Synthetic account '||i) from generate_series(${n},${last}) i;`);}
 const seedMs=performance.now()-start;previous=count;
 sql('analyze admin_private.user_directory;analyze admin_private.ops_records;analyze admin_private.metric_cells;');
 const identity=`begin;set local request.jwt.claim.sub='${admin}';set local request.admin.aal2='true';set local request.admin.mfa_at='${new Date().toISOString()}';set local request.admin.auth_session='${auth}';set local role castly_api;insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values('${admin}','${auth}',1,'synthetic','other') returning id \\gset\nselect set_config('request.admin.session',:'id',true);\n`;
 const queries={directory:"select user_id,display_name from admin_private.user_directory where user_id>'76000000-0000-0000-0000-000000005000' order by user_id limit 26",analytics:"select day,kind,status,sum(value) from admin_private.metric_cells where day between current_date-29 and current_date group by day,kind,status order by day,kind,status limit 1001"};
 const measurements={accounts:count,seed_ms:seedMs,database_bytes:Number(sql('select pg_database_size(current_database());')),queries:{}};
 for(const [name,query]of Object.entries(queries)){
  const raw=sql(identity+Array.from({length:40},()=>`explain(analyze,buffers,format json) ${query};`).join('\n')+'rollback;');
  const text=raw.slice(raw.indexOf('['));const plans=[];let level=0,start=0,inString=false,escape=false;
  for(let i=0;i<text.length;i++){const c=text[i];if(inString){if(escape)escape=false;else if(c==='\\')escape=true;else if(c==='"')inString=false;continue;}if(c==='"')inString=true;else if(c==='['){if(level++===0)start=i;}else if(c===']'&&--level===0)plans.push(JSON.parse(text.slice(start,i+1))[0]);}
  const times=plans.map(v=>v['Execution Time']).sort((a,b)=>a-b);const percentile=q=>times[Math.min(times.length-1,Math.ceil(times.length*q)-1)];
  measurements.queries[name]={samples:times.length,p50_execution_ms:percentile(.5),p95_execution_ms:percentile(.95),p99_execution_ms:percentile(.99),note:'40 warm single-client SQL executions. p99 equals max; not an API/load or capacity claim.'};
  fs.writeFileSync(`${output}/${count}-${name}-plans.json`,JSON.stringify(plans,null,2)+'\n');
 }
 results.push(measurements);fs.writeFileSync(`${output}/results.json`,JSON.stringify(results,null,2)+'\n');console.log(`PASS local synthetic tier ${count}`);
}
