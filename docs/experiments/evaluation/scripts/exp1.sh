#!/usr/bin/env bash
# exp1.sh <app>: Experiment 1 (PROTOCOL.md) for one application. New project, recorded load, analysis copy, analysis,
# then the export of every problem, every suggestion and the B1 top 10 to results/exp1/<app>/<start time>/.
# Saved: ids, types, endpoints, normalized SQL (no values), numbers; never the access key.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
app=${1:?app}
started=$(date -u +%Y-%m-%dT%H%M)
out=$eval_dir/results/exp1/$app/$started
mkdir -p "$out"
r=$(call POST /projects "{\"name\":\"Eval $app $started\"}")
project=$(jq -r .project.id <<< "$r")
jq -r .accessKey <<< "$r" > "$work/key-$app"; chmod 600 "$work/key-$app"
jq '.project | {id, name, createdAt}' <<< "$r" > "$out/project.json"
log "project $project for $app"

"$here/app.sh" "$app" stop
"$here/app.sh" "$app" start "$(cat "$work/key-$app")"
"$here/app.sh" "$app" load | tee "$out/load.txt" >&2
sleep 12 # the collector sends at least every 5 s
"$here/app.sh" "$app" stop

snap=eval-$app-$started.dump
"$here/app.sh" "$app" dump "$loop_work/snapshots/$snap"
call POST "/projects/$project/snapshots" "{\"fileName\":\"$snap\"}" | jq '{id, fileName}' > "$out/snapshot.json"
analyse "$project" > "$out/analysis.json"
run=$(jq -r .id "$out/analysis.json")
log "analysis $run done"

# every problem of this analysis with what matching needs
qdb -A -F $'\t' -P footer=off -c "
  select p.id, p.type, p.status, coalesce(e.name, '') endpoint,
         coalesce(fe.table_name, (select string_agg(f.value, ',') from problem_fact f
                                  where f.problem_id = p.id and f.analysis_run_id = d.analysis_run_id
                                    and f.name in ('table', 'table_name')), '') as tbl,
         d.calls, round(d.total_duration_ns / 1e6, 1) total_ms,
         coalesce(fe.no_suggestion_reason, '') no_suggestion,
         (select count(*) from recommendation r where r.problem_id = p.id and r.merged_into_id is null) suggestions,
         replace(q.fingerprint_sql, E'\n', ' ') sql
  from problem_detection d join problem p on p.id = d.problem_id
  join query_fingerprint q on q.id = p.fingerprint_id
  left join endpoint e on e.id = p.endpoint_id
  left join full_scan_evidence fe on fe.problem_id = p.id and fe.analysis_run_id = d.analysis_run_id
  where d.analysis_run_id = $run order by p.type, endpoint, p.id" > "$out/problems.tsv"
qdb -A -F $'\t' -P footer=off -c "
  select f.problem_id, f.name, f.value from problem_fact f where f.analysis_run_id = $run
  order by f.problem_id, f.position" > "$out/problem-facts.tsv"
qdb -A -F $'\t' -P footer=off -c "
  select r.id, r.kind, r.status, r.problem_id, coalesce(ir.index_ddl, '') index_ddl,
         coalesce(o.batch_size::text, '') batch, coalesce(o.after_sql_note, '') after_note,
         replace(r.summary, E'\n', ' ') summary
  from recommendation r left join index_recommendation ir on ir.recommendation_id = r.id
  left join orm_fix_recommendation o on o.recommendation_id = r.id
  where r.project_id = $project and r.merged_into_id is null order by r.id" > "$out/suggestions.tsv"
# B1: the 10 fingerprints with the largest total time in the analysed window (the window ends at the newest statement)
qdb -A -F $'\t' -P footer=off -c "
  with w as (select max(started_at) - interval '${EVAL_WINDOW:-2 minutes}' lo from statement_event where project_id = $project)
  select row_number() over (order by sum(s.duration_ns) desc) rank, q.id fingerprint_id,
         round(sum(s.duration_ns) / 1e6, 1) total_ms, count(*) calls,
         string_agg(distinct coalesce(e.name, '-'), ' | ') endpoints, replace(q.fingerprint_sql, E'\n', ' ') sql
  from statement_event s join w on s.started_at >= w.lo
  join statement_text t on t.id = s.statement_text_id join query_fingerprint q on q.id = t.fingerprint_id
  left join endpoint e on e.id = s.endpoint_id
  where s.project_id = $project group by q.id, q.fingerprint_sql order by sum(s.duration_ns) desc limit 10" > "$out/b1-top10.tsv"
qdb -A -F $'\t' -P footer=off -c "
  select count(*) statements, count(distinct request_id) requests, count(distinct statement_text_id) texts
  from statement_event where project_id = $project" > "$out/statements.tsv"
log "results in $out: $(($(wc -l < "$out/problems.tsv") - 1)) problems, $(($(wc -l < "$out/suggestions.tsv") - 1)) suggestions"
echo "$project" > "$out/project-id"
