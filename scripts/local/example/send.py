# Batch of the example test run (compose.yml): what the collector starter sends (protocol: qopt-protocol).
import json, os, time, urllib.request
now = int(time.time()*1000)
st = []
# N+1: one request, 1 owners query + 15 visits queries with different parameter
st.append(dict(requestId="r1", endpoint="GET /owners", startedAtEpochMillis=now-900, durationNanos=900000,
  sql="select o.id,o.last_name from owners o where o.last_name like ?", params=[dict(index=1,jdbcType="VARCHAR",isNull=False,length="UP_TO_8",leadingWildcard=False,trailingWildcard=True)],
  location=dict(className="org.example.OwnerController",methodName="find",lineNumber=40), batchSize=1, success=True))
for i in range(15):
  st.append(dict(requestId="r1", endpoint="GET /owners", startedAtEpochMillis=now-800+i, durationNanos=300000,
    sql="select v.id,v.visit_date from visits v where v.pet_id=?", params=[dict(index=1,jdbcType="INTEGER",isNull=False,length="NOT_APPLICABLE",leadingWildcard=False,trailingWildcard=False)],
    location=dict(className="org.example.OwnerController",methodName="find",lineNumber=42), batchSize=1, success=True))
# full scan candidate on a 50k-row table
st.append(dict(requestId="r2", endpoint="GET /visits/search", startedAtEpochMillis=now-500, durationNanos=25000000,
  sql="select v.id from visits v where v.description=?", params=[dict(index=1,jdbcType="VARCHAR",isNull=False,length="UP_TO_8",leadingWildcard=False,trailingWildcard=False)],
  location=dict(className="org.example.VisitController",methodName="search",lineNumber=17), batchSize=1, success=True))
batch = dict(protocolVersion=1, appName="foreign-test-app", collectorVersion="0.1.0", sentAtEpochMillis=now, droppedEvents=0, statements=st)
req = urllib.request.Request(os.environ["QOPT_COLLECTOR_URL"] + "/api/v1/ingest/batches", data=json.dumps(batch).encode(),
  headers={"Content-Type":"application/json","Authorization":"Bearer "+os.environ["QOPT_TOKEN"]})
print(urllib.request.urlopen(req).status)
