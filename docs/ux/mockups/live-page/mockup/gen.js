const fs=require('fs');const out=__dirname+'/';
const sp=fs.readFileSync(__dirname+'/../../../../../qopt-web/public/icons/sprite.svg','utf8').replace(/\n/g,'');
const ic=(n,s=16,c='currentColor')=>{const m=sp.match(new RegExp('<symbol id="'+n+'"[^>]*>(.*?)</symbol>'));const inner=m[1].replace(/<(\w+)([^>]*)\/>/g,'<$1$2></$1>');
 return `<svg aria-hidden="true" width="${s}" height="${s}" viewBox="0 0 24 24" fill="none" stroke="${c}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="flex: none">${inner}</svg>`};
const mono="font-family: 'Geist Mono', ui-monospace, monospace";
const card='box-sizing: border-box; background: #ffffff; border: 1px solid #e4e7ec; border-radius: 8px';
const muted='color: #4a5260';
const DB='#3554f0',APP='#9aa1ad';
const info=(t)=>`<button type="button" title="${t}" aria-label="${t}" style="display: inline-flex; padding: 4px; margin: -4px; border: 0; background: none; color: #646c79">${ic('info',14)}</button>`;
const dot='<span style="width: 8px; height: 8px; border-radius: 50%; background: #15803d; flex: none; box-shadow: 0 0 0 3px #d5eddf"></span>';
const page=(title,w,h,body,logic)=>`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>${title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Geist:wght@400;500;600&amp;family=Geist+Mono:wght@400;500&amp;display=swap">
<style>
body{margin:0;background:#f7f8fa}
a{color:#14171c;text-decoration:none}a:hover{color:#3554f0}
button,select,input{font:inherit}button{cursor:pointer}
.ep{border-collapse:separate;border-spacing:0;overflow:clip}
.ep tbody tr:last-child td,.ep tbody tr:last-child th{border-bottom:0}
.ep tbody tr:hover{background:#f7f8fa}
:focus-visible{outline:2px solid #3554f0;outline-offset:2px}
</style>
</helmet>
${body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{"$preview":{"width":${w},"height":${h}}}'>
${logic}
</script>
</body>
</html>
`;
const logic=(sel)=>`const DATA = [
  { id: 'owners', name: 'GET /owners', req: 48210, app: 56, db: 356, p95: 690, min: 38, max: 2140, q: 21,
    problems: [
      { type: 'N+1', bg: '#f5efff', fg: '#6526b8', title: 'Visits loaded one pet at a time' },
      { type: 'Full scan', bg: '#eaf5fb', fg: '#0b5a80', title: 'Owners searched without an index' } ],
    fixes: [
      { title: 'Load visits in batches', gain: '4.6×', verified: true },
      { title: 'Add an index on owners.last_name', gain: '1.1×', verified: true },
      { title: 'Fetch visits with a join', gain: 'Not verified', verified: false } ] },
  { id: 'owner', name: 'GET /owners/{ownerId}', req: 20140, app: 42, db: 96, p95: 240, min: 21, max: 610, q: 14,
    problems: [
      { type: 'N+1', bg: '#f5efff', fg: '#6526b8', title: 'Pets loaded one owner at a time' },
      { type: 'Full scan', bg: '#eaf5fb', fg: '#0b5a80', title: 'Visits filtered without an index' } ],
    fixes: [ { title: 'Add an index on visits.pet_id', gain: 'Not verified', verified: false } ] },
  { id: 'vets', name: 'GET /vets.html', req: 11060, app: 25, db: 71, p95: 160, min: 18, max: 420, q: 13,
    problems: [ { type: 'N+1', bg: '#f5efff', fg: '#6526b8', title: 'Specialties loaded one vet at a time' } ],
    fixes: [ { title: 'Load specialties with the vets', gain: '2.1×', verified: true } ] },
  { id: 'edit', name: 'POST /owners/{ownerId}/edit', req: 940, app: 32, db: 52, p95: 150, min: 24, max: 380, q: 12,
    problems: [ { type: 'N+1', bg: '#f5efff', fg: '#6526b8', title: 'Owner updates repeated for each pet' } ],
    fixes: [ { title: 'Update pets in one batch', gain: 'Not verified', verified: false } ] },
  { id: 'pet', name: 'GET /owners/{ownerId}/pets/new', req: 1310, app: 22, db: 9, p95: 58, min: 11, max: 120, q: 2, problems: [], fixes: [] },
  { id: 'oups', name: 'GET /oups', req: 620, app: 4, db: 0, p95: 9, min: 2, max: 31, q: 0, problems: [], fixes: [] },
];
const PERIODS = {
  '5 min': { f: 0.0004, t: 0.94, x: ['22:23', 'now'] },
  '1 h': { f: 0.0045, t: 0.97, x: ['21:28', 'now'] },
  '24 h': { f: 0.0382, t: 1.03, x: ['25 Dec', 'now'] },
  '7 d': { f: 0.21, t: 1.06, x: ['19 Dec', 'now'] },
  'All time': { f: 1, t: 1, x: ['29 Nov', 'now'] },
};
const SOURCES = { All: [1, 1], Application: [0.86, 0.97], Tests: [0.14, 1.18] };
const SHAPE = [0.82, 0.86, 0.84, 0.95, 1.02, 0.98, 1.1, 1.22, 1.12, 1.06, 1.08, 0.95];
const n = (v) => Math.round(v).toLocaleString('en-US');
const WORDS = (c, w) => c + ' ' + w + (c === 1 ? '' : 's');
class Component extends DCLogic {
  state = { period: 'All time', source: 'All', sort: 'avg', find: '', sel: ${JSON.stringify(sel)} };
  chart(db, app, w, h) {
    const top = (db + app) * 1.3, X = (i) => (i * w) / 11, Y = (v) => h - (v / top) * h;
    const a = SHAPE.map((s, i) => [X(i), Y(db * s)]), b = SHAPE.map((s, i) => [X(i), Y(db * s + app)]);
    const L = (p) => p.map((q) => q[0].toFixed(1) + ' ' + q[1].toFixed(1)).join(' L ');
    const rev = (p) => p.slice().reverse();
    return {
      dbArea: 'M 0 ' + h + ' L ' + L(a) + ' L ' + w + ' ' + h + ' Z', dbLine: 'M ' + L(a),
      appArea: 'M ' + L(b) + ' L ' + L(rev(a)) + ' Z', appLine: 'M ' + L(b),
      hits: SHAPE.map((s, i) => ({ x: Math.max(0, X(i) - w / 22), w: w / 11, tip: n(db * s + app) + ' ms, database ' + n(db * s) + ' ms' })),
    };
  }
  renderVals() {
    const s = this.state, P = PERIODS[s.period], S = SOURCES[s.source];
    const all = DATA.map((d) => {
      const t = P.t * S[1], db = d.db * t, app = d.app * t;
      return { ...d, req: Math.max(1, d.req * P.f * S[0]), db, app, avg: db + app, p95: d.p95 * t, min: d.min, max: d.max * Math.min(1, 0.6 + P.f) };
    });
    const total = all.reduce((x, d) => x + d.req, 0);
    const mean = (k) => all.reduce((x, d) => x + d[k] * d.req, 0) / total;
    const byAvg = all.slice().sort((a, b) => b.avg - a.avg), slow = byAvg[0], fast = byAvg[byAvg.length - 1];
    const maxAvg = slow.avg;
    const view = (d) => ({
      ...d, reqT: n(d.req), avgT: n(d.avg) + ' ms', p95T: n(d.p95) + ' ms', minT: n(d.min) + ' ms', maxT: n(d.max) + ' ms',
      dbT: n(d.db) + ' ms', appT: n(d.app) + ' ms', share: Math.round((d.db / d.avg) * 100) + '%',
      dbW: ((d.db / maxAvg) * 100).toFixed(1) + '%', appW: ((d.app / maxAvg) * 100).toFixed(1) + '%',
      dbF: ((d.db / d.avg) * 100).toFixed(1) + '%', appF: ((d.app / d.avg) * 100).toFixed(1) + '%',
      tip: 'Database ' + n(d.db) + ' ms, application ' + n(d.app) + ' ms',
      hasP: d.problems.length > 0, hasF: d.fixes.length > 0, none: !d.problems.length && !d.fixes.length,
      pT: WORDS(d.problems.length, 'problem'), fT: WORDS(d.fixes.length, 'suggestion'),
      open: () => this.setState({ sel: s.sel === d.id ? null : d.id }), bg: s.sel === d.id ? '#eef1fe' : 'transparent', expanded: s.sel === d.id,
      fixes: d.fixes.map((f) => ({ ...f, fg: f.verified ? '#0e6e3d' : '#4a5260' })),
    });
    const rows = all.filter((d) => d.name.toLowerCase().includes(s.find.toLowerCase())).sort((a, b) => b[s.sort] - a[s.sort]).map(view);
    const cur = all.find((d) => d.id === s.sel);
    const col = (k) => ({ go: () => this.setState({ sort: k }), on: s.sort === k, aria: s.sort === k ? 'descending' : 'none' });
    return {
      rows, empty: !rows.length, slow: view(slow), fast: view(fast), avgT: n(mean('avg')), dbShare: Math.round((mean('db') / mean('avg')) * 100) + '%', totalT: n(total),
      chart: this.chart(mean('db'), mean('app'), 480, 84), x0: P.x[0], x1: P.x[1], period: s.period,
      periods: Object.keys(PERIODS).map((k) => ({ k, on: k === s.period, bg: k === s.period ? '#14171c' : 'transparent', fg: k === s.period ? '#ffffff' : '#4a5260', go: () => this.setState({ period: k }) })),
      setPeriod: (e) => this.setState({ period: e.target.value }), source: s.source, setSource: (e) => this.setState({ source: e.target.value }),
      find: s.find, setFind: (e) => this.setState({ find: e.target.value }),
      sReq: col('req'), sAvg: col('avg'), sP95: col('p95'),
      pane: !!cur, cur: view(cur || slow), curChart: this.chart((cur || slow).db, (cur || slow).app, 320, 72), close: () => this.setState({ sel: null }),
    };
  }
}`;
const nav=[['circle-alert','Problems','5'],['lightbulb','Suggestions','7'],['flask-conical','Verifications','5'],['sliders-horizontal','Project settings','']];
const sidebar=(state,counts)=>`<aside aria-label="Main menu" style="flex: 1 1 200px; max-width: 100%; box-sizing: border-box; padding: 16px 12px; display: flex; flex-direction: column; gap: 16px; background: #f3f4f7; border-right: 1px solid #e4e7ec">
<div style="display: flex; align-items: center; gap: 10px; padding-left: 4px; font-size: 15px; line-height: 26px; font-weight: 600"><svg aria-hidden="true" width="26" height="26" viewBox="0 0 26 26"><rect width="26" height="26" rx="6" fill="#14171c"></rect><rect x="6" y="8" width="13" height="3.5" rx="1.75" fill="#f7f8fa"></rect><rect x="6" y="14.5" width="6.5" height="3.5" rx="1.75" fill="#f7f8fa"></rect></svg><span>Query Optimizer</span></div>
<div style="border: 1px solid #7d8592; border-radius: 6px; background: #ffffff; padding: 4px 8px 6px; display: flex; flex-direction: column; font-size: 12px; line-height: 16px; gap: 2px">
<span style="${muted}">Project</span><span style="display: flex; justify-content: space-between; align-items: center; font-size: 13px; font-weight: 500">Spring PetClinic ${ic('chevron-down')}</span>
${state}</div>
<nav aria-label="Sections" style="display: flex; flex-direction: column; gap: 2px">
${nav.map(([i,l,c])=>`<a href="#live" style="display: flex; align-items: center; gap: 10px; min-height: 36px; padding: 0 10px; border-radius: 6px; color: #4a5260">${ic(i)}<span style="flex: 1">${l}</span>${!counts?'':l=='Problems'?`<span style="min-width: 20px; height: 20px; border-radius: 10px; background: #3554f0; color: #ffffff; font-size: 12px; line-height: 20px; text-align: center">${c}</span>`:`<span>${c}</span>`}</a>`).join('\n')}
</nav></aside>`;
const liveLink=`<a href="#live" aria-current="page" style="display: inline-flex; align-self: flex-start; align-items: center; gap: 6px; padding: 2px 8px 2px 4px; margin-left: -4px; border-radius: 6px; background: #e9ecf1; font-weight: 500; color: #14171c">${dot}Live</a>`;
const offLink=`<a href="#live" aria-current="page" style="display: inline-flex; align-self: flex-start; align-items: center; gap: 6px; padding: 2px 8px 2px 4px; margin-left: -4px; border-radius: 6px; background: #e9ecf1; font-weight: 500; color: #14171c"><span style="width: 8px; height: 8px; border-radius: 50%; background: #7d8592"></span>Not connected</a>`;
const legend=`<span style="display: inline-flex; align-items: center; gap: 6px"><span style="width: 8px; height: 8px; border-radius: 2px; background: ${DB}"></span>Database</span><span style="display: inline-flex; align-items: center; gap: 6px"><span style="width: 8px; height: 8px; border-radius: 2px; background: ${APP}"></span>Application</span>`;
const svg=(v,w,h,label)=>`<svg role="img" aria-label="${label}" viewBox="0 0 ${w} ${h}" preserveAspectRatio="none" style="display: block; width: 100%; height: ${h}px"><path d="{{ ${v}.appArea }}" fill="${APP}" fill-opacity="0.22"></path><path d="{{ ${v}.dbArea }}" fill="${DB}" fill-opacity="0.12"></path><path d="{{ ${v}.appLine }}" fill="none" stroke="${APP}" stroke-width="2" vector-effect="non-scaling-stroke"></path><path d="{{ ${v}.dbLine }}" fill="none" stroke="${DB}" stroke-width="2" vector-effect="non-scaling-stroke"></path><sc-for list="{{ ${v}.hits }}" as="p" hint-placeholder-count="12"><rect x="{{ p.x }}" y="0" width="{{ p.w }}" height="${h}" fill="transparent"><title>{{ p.tip }}</title></rect></sc-for></svg>
<div style="display: flex; justify-content: space-between; ${mono}; font-size: 11px; line-height: 16px; ${muted}"><span>{{ x0 }}</span><span>{{ x1 }}</span></div>`;
const big='font-size: 28px; line-height: 36px; font-weight: 600; letter-spacing: -0.01em';
const tAvg=`<section style="${card}; flex: 2 1 420px; min-width: 0; padding: 14px 16px; display: flex; flex-wrap: wrap; gap: 8px 24px">
<div style="display: flex; flex-direction: column; gap: 4px; flex: 1 1 130px"><span style="display: flex; align-items: center; gap: 6px; ${muted}">Average response ${info('Mean time of a request, from its arrival to the response. Includes all endpoints of the period.')}</span><span style="${big}">{{ avgT }} ms</span><span style="font-size: 12px; line-height: 16px; ${muted}">{{ dbShare }} in the database</span></div>
<div style="flex: 3 1 230px; min-width: 0; display: flex; flex-direction: column; gap: 4px"><div style="display: flex; justify-content: flex-end; gap: 12px; font-size: 12px; line-height: 16px; ${muted}">${legend}</div>${svg('chart',480,84,'Average response over the period, split into database and application time')}</div></section>`;
const tEnd=(v,l)=>`<button type="button" onClick="{{ ${v}.open }}" style="${card}; flex: 1 1 150px; min-width: 0; padding: 14px 16px; display: flex; flex-direction: column; align-items: flex-start; gap: 4px; text-align: left; color: #14171c"><span style="${muted}">${l}</span><span style="${big}">{{ ${v}.avgT }}</span><span style="${mono}; font-size: 12px; line-height: 18px; overflow-wrap: anywhere">{{ ${v}.name }}</span><span style="font-size: 12px; line-height: 16px; ${muted}">{{ ${v}.share }} in the database</span></button>`;
const tNow=`<section style="${card}; flex: 1 1 150px; min-width: 0; padding: 14px 16px; display: flex; flex-direction: column; gap: 4px"><span style="display: flex; align-items: center; gap: 6px; ${muted}">Now ${info('1,214,300 queries in 19,406 batches received since 29 Nov 2026')}</span><span style="${big}">3.2 / s</span><span style="font-size: 12px; line-height: 18px">requests</span><span style="font-size: 12px; line-height: 16px; ${muted}">Last data 2 s ago</span></section>`;
const badge=(k)=>k=='p'?`<a href="#live" style="display: inline-flex; align-items: center; gap: 4px; min-height: 24px; padding: 0 8px; border-radius: 6px; background: #fef1f0; color: #a8231a; font-size: 12px; font-weight: 500; white-space: nowrap">${ic('circle-alert',14)}{{ r.pT }}</a>`:`<a href="#live" style="display: inline-flex; align-items: center; gap: 4px; min-height: 24px; padding: 0 8px; border-radius: 6px; background: #eef4ff; color: #1849a9; font-size: 12px; font-weight: 500; white-space: nowrap">${ic('lightbulb',14)}{{ r.fT }}</a>`;
const found=`<div style="display: flex; flex-wrap: wrap; gap: 6px"><sc-if value="{{ r.hasP }}" hint-placeholder-val="{{ true }}">${badge('p')}</sc-if><sc-if value="{{ r.hasF }}" hint-placeholder-val="{{ true }}">${badge('f')}</sc-if><sc-if value="{{ r.none }}" hint-placeholder-val="{{ false }}"><span style="${muted}">None</span></sc-if></div>`;
const bar=(o,a,b,h=6)=>`<span title="{{ ${o}.tip }}" style="flex: 1; min-width: 0; display: flex; gap: 2px; height: ${h}px"><span style="width: {{ ${o}.${a} }}; background: ${DB}; border-radius: 2px"></span><span style="width: {{ ${o}.${b} }}; background: ${APP}; border-radius: 0 3px 3px 0"></span></span>`;
const th=(w,a='left')=>`width: ${w}%; padding: 10px 16px; text-align: ${a}; font-weight: 500; font-size: 12px; line-height: 16px; border-bottom: 1px solid #e4e7ec`;
const td='padding: 14px 16px; border-bottom: 1px solid #e4e7ec; vertical-align: middle';
const sortB=(v,l)=>`<button type="button" onClick="{{ ${v}.go }}" style="display: inline-flex; align-items: center; gap: 4px; padding: 4px 0; border: 0; background: none; color: #14171c; font-weight: 500">${l}<sc-if value="{{ ${v}.on }}" hint-placeholder-val="{{ false }}">${ic('arrow-down',14)}</sc-if></button>`;
const table=`<div style="${card}; flex: 999 1 560px; min-width: 0; overflow-x: auto"><table class="ep" style="width: 100%; min-width: 760px; table-layout: fixed">
<thead><tr><th scope="col" style="${th(32)}">Endpoint</th><th scope="col" aria-sort="{{ sReq.aria }}" style="${th(10,'right')}">${sortB('sReq','Requests')}</th><th scope="col" aria-sort="{{ sAvg.aria }}" style="${th(23)}">${sortB('sAvg','Average response')}</th><th scope="col" aria-sort="{{ sP95.aria }}" style="${th(11,'right')}">${sortB('sP95','p95')}</th><th scope="col" style="${th(24)}">Found</th></tr></thead>
<tbody><sc-for list="{{ rows }}" as="r" hint-placeholder-count="6"><tr style="background: {{ r.bg }}">
<th scope="row" style="${td}; text-align: left; font-weight: 400"><button type="button" onClick="{{ r.open }}" aria-expanded="{{ r.expanded }}" style="padding: 4px 0; border: 0; background: none; text-align: left; color: #14171c; ${mono}; font-size: 12px; line-height: 18px; overflow-wrap: anywhere">{{ r.name }}</button></th>
<td style="${td}; text-align: right; font-variant-numeric: tabular-nums">{{ r.reqT }}</td>
<td style="${td}"><div style="display: flex; align-items: center; gap: 12px">${bar('r','dbW','appW')}<span style="width: 52px; text-align: right; font-weight: 500; font-variant-numeric: tabular-nums">{{ r.avgT }}</span></div></td>
<td style="${td}; text-align: right; font-variant-numeric: tabular-nums">{{ r.p95T }}</td>
<td style="${td}">${found}</td></tr></sc-for></tbody></table>
<sc-if value="{{ empty }}" hint-placeholder-val="{{ false }}"><p style="margin: 0; padding: 24px 16px; ${muted}">No endpoint matches.</p></sc-if></div>`;
const kv=(l,v)=>`<div style="display: flex; flex-direction: column; gap: 2px"><dt style="font-size: 12px; line-height: 16px; ${muted}">${l}</dt><dd style="margin: 0; font-weight: 600; font-size: 15px; line-height: 20px">${v}</dd></div>`;
const h3='margin: 0; font-size: 13px; line-height: 20px; font-weight: 600';
const detail=`<dl style="margin: 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 8px">${kv('Fastest','{{ cur.minT }}')}${kv('Average','{{ cur.avgT }}')}${kv('p95','{{ cur.p95T }}')}${kv('Slowest','{{ cur.maxT }}')}</dl>
<div style="display: flex; flex-direction: column; gap: 6px"><span style="display: flex; gap: 2px; height: 8px"><span style="width: {{ cur.dbF }}; background: ${DB}; border-radius: 4px 2px 2px 4px"></span><span style="width: {{ cur.appF }}; background: ${APP}; border-radius: 2px 4px 4px 2px"></span></span><div style="display: flex; flex-wrap: wrap; justify-content: space-between; gap: 4px 12px; font-size: 12px; line-height: 16px; ${muted}"><span style="display: inline-flex; align-items: center; gap: 6px"><span style="width: 8px; height: 8px; border-radius: 2px; background: ${DB}"></span><span>Database {{ cur.dbT }}, {{ cur.q }} queries</span></span><span style="display: inline-flex; align-items: center; gap: 6px"><span style="width: 8px; height: 8px; border-radius: 2px; background: ${APP}"></span><span>Application {{ cur.appT }}</span></span></div></div>
<div style="display: flex; flex-direction: column; gap: 4px">${svg('curChart',320,72,'Average response of this endpoint over the period')}</div>
<sc-if value="{{ cur.hasP }}" hint-placeholder-val="{{ true }}"><section style="display: flex; flex-direction: column"><h3 style="${h3}">Problems</h3><sc-for list="{{ cur.problems }}" as="p" hint-placeholder-count="2"><a href="#live" style="display: flex; align-items: center; gap: 8px; min-height: 44px; border-bottom: 1px solid #e4e7ec"><span style="padding: 2px 8px; border-radius: 6px; background: {{ p.bg }}; color: {{ p.fg }}; font-size: 12px; line-height: 18px; font-weight: 500; white-space: nowrap">{{ p.type }}</span><span style="flex: 1; min-width: 0">{{ p.title }}</span>${ic('chevron-right',16,'#646c79')}</a></sc-for></section></sc-if>
<sc-if value="{{ cur.hasF }}" hint-placeholder-val="{{ true }}"><section style="display: flex; flex-direction: column"><h3 style="${h3}">Suggestions</h3><sc-for list="{{ cur.fixes }}" as="f" hint-placeholder-count="2"><a href="#live" style="display: flex; align-items: center; gap: 8px; min-height: 44px; border-bottom: 1px solid #e4e7ec"><span style="flex: 1; min-width: 0">{{ f.title }}</span><span style="color: {{ f.fg }}; font-size: 12px; font-weight: 500; white-space: nowrap">{{ f.gain }}</span>${ic('chevron-right',16,'#646c79')}</a></sc-for></section></sc-if>
<sc-if value="{{ cur.none }}" hint-placeholder-val="{{ false }}"><p style="margin: 0; ${muted}">No problems found.</p></sc-if>`;
const pane=`<sc-if value="{{ pane }}" hint-placeholder-val="{{ false }}"><section aria-label="Endpoint details" style="${card}; flex: 1 1 368px; min-width: 0; padding: 16px; display: flex; flex-direction: column; gap: 16px"><div style="display: flex; justify-content: space-between; align-items: flex-start; gap: 8px"><h2 style="margin: 0; ${mono}; font-size: 14px; line-height: 24px; font-weight: 500; overflow-wrap: anywhere">{{ cur.name }}</h2><button type="button" onClick="{{ close }}" aria-label="Close" style="display: inline-flex; padding: 6px; border: 0; background: none; color: #4a5260">${ic('x')}</button></div>${detail}</section></sc-if>`;
const seg=`<div role="group" aria-label="Period" style="display: flex; flex-wrap: wrap; padding: 2px; border: 1px solid #e4e7ec; border-radius: 8px; background: #ffffff"><sc-for list="{{ periods }}" as="p" hint-placeholder-count="5"><button type="button" onClick="{{ p.go }}" aria-pressed="{{ p.on }}" style="min-height: 28px; padding: 0 12px; border: 0; border-radius: 6px; background: {{ p.bg }}; color: {{ p.fg }}; font-weight: 500">{{ p.k }}</button></sc-for></div>`;
const srcSel=(h)=>`<label style="display: inline-flex; align-items: center; gap: 4px; min-height: ${h}px; box-sizing: border-box; padding: 0 8px; border: 1px solid #7d8592; border-radius: 6px; background: #ffffff"><span style="${muted}">Source:</span><select value="{{ source }}" onChange="{{ setSource }}" style="border: 0; background: none; font-weight: 500; color: #14171c; min-height: ${h-2}px"><option value="All">All</option><option value="Application">Application</option><option value="Tests">Tests</option></select></label>`;
const search=(h,f)=>`<label style="${f}; display: flex; align-items: center; gap: 8px; min-height: ${h}px; box-sizing: border-box; padding: 0 10px; border: 1px solid #7d8592; border-radius: 6px; background: #ffffff; color: #4a5260">${ic('search')}<input type="search" aria-label="Search endpoints" placeholder="Search" value="{{ find }}" onInput="{{ setFind }}" style="flex: 1; min-width: 0; border: 0; outline-offset: 4px; background: none; color: #14171c"></label>`;
const base="font-family: 'Geist', system-ui, sans-serif; font-size: 13px; line-height: 20px; color: #14171c";
const glow='background: radial-gradient(400px 272px at calc(100% - 64px) 32px, rgba(53,84,240,0.09), transparent), radial-gradient(272px 208px at calc(100% - 448px) 16px, rgba(47,143,104,0.07), transparent), #f7f8fa';
const shell=(state,main,counts=true)=>`<div id="live" style="${base}; min-height: 100vh; display: flex; flex-wrap: wrap; background: #f7f8fa">${sidebar(state,counts)}<main style="flex: 999 1 560px; min-width: 0; box-sizing: border-box; padding: 24px; display: flex; flex-direction: column; gap: 16px; ${glow}">${main}</main></div>`;
const h1='margin: 0; font-size: 24px; line-height: 31px; font-weight: 600; letter-spacing: -0.01em';
const desk=`<header style="display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px"><div style="display: flex; align-items: baseline; gap: 12px"><h1 style="${h1}">Live</h1><span style="${muted}">Spring PetClinic · {{ period }} · {{ totalT }} requests</span></div>${seg}</header>
<div style="display: flex; flex-wrap: wrap; gap: 12px">${tAvg}${tEnd('slow','Slowest')}${tEnd('fast','Fastest')}${tNow}</div>
<div style="display: flex; flex-wrap: wrap; gap: 8px">${search(32,'flex: 0 1 300px')}${srcSel(32)}</div>
<div style="display: flex; flex-wrap: wrap; align-items: flex-start; gap: 16px">${table}${pane}</div>`;
const tabs=[['circle-alert','Problems'],['lightbulb','Suggestions'],['flask-conical','Verifications'],['sliders-horizontal','Settings']];
const flat=(t)=>t.replace(/<button type="button" onClick="[^"]*"/,'<div').replace('</button>','</div>');
const phone=`<div id="live" style="${base}; width: 390px; height: 1090px; box-sizing: border-box; display: flex; flex-direction: column; ${glow}">
<main style="flex: 1; min-height: 0; padding: 16px; display: flex; flex-direction: column; gap: 12px">
<header style="display: flex; align-items: center; gap: 10px"><h1 style="${h1}">Live</h1><span style="display: inline-flex; align-items: center; gap: 8px; ${muted}">${dot}3.2 requests / s</span></header>
<div style="display: flex; gap: 8px"><label style="flex: 1; display: flex; align-items: center; gap: 4px; min-height: 44px; box-sizing: border-box; padding: 0 8px; border: 1px solid #7d8592; border-radius: 6px; background: #ffffff"><span style="${muted}">Period:</span><select value="{{ period }}" onChange="{{ setPeriod }}" style="flex: 1; min-width: 0; min-height: 42px; border: 0; background: none; font-weight: 500; color: #14171c"><sc-for list="{{ periods }}" as="p" hint-placeholder-count="5"><option value="{{ p.k }}">{{ p.k }}</option></sc-for></select></label>${srcSel(44)}</div>
<section style="${card}; padding: 14px 16px; display: flex; flex-direction: column; gap: 6px"><div style="display: flex; justify-content: space-between; align-items: flex-end"><div style="display: flex; flex-direction: column"><span style="${muted}">Average response</span><span style="${big}">{{ avgT }} ms</span></div><div style="display: flex; gap: 12px; font-size: 12px; line-height: 16px; ${muted}">${legend}</div></div>${svg('chart',480,84,'Average response over the period, split into database and application time')}</section>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px">${flat(tEnd('slow','Slowest'))}${flat(tEnd('fast','Fastest'))}</div>
<ul style="${card}; list-style: none; margin: 0; padding: 0 16px"><sc-for list="{{ rows }}" as="r" hint-placeholder-count="6"><li style="padding: 12px 0; border-bottom: 1px solid #e4e7ec; display: flex; flex-direction: column; gap: 6px"><div style="display: flex; justify-content: space-between; gap: 12px"><span style="${mono}; font-size: 12px; overflow-wrap: anywhere">{{ r.name }}</span><span style="font-weight: 600; white-space: nowrap">{{ r.avgT }}</span></div><div style="display: flex">${bar('r','dbW','appW')}</div>${found.replace(/min-height: 24px/g,'min-height: 32px')}</li></sc-for></ul>
</main>
<nav aria-label="Sections" style="flex: none; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); height: 56px; background: #ffffff; border-top: 1px solid #e4e7ec">${tabs.map(([i,l])=>`<a href="#live" style="display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; font-size: 11px; line-height: 14px; color: #4a5260">${ic(i,20)}${l}</a>`).join('')}</nav></div>`;
const empty=`<header style="display: flex; align-items: baseline; gap: 12px"><h1 style="${h1}">Live</h1><span style="${muted}">Spring PetClinic</span></header>
<section style="${card}; padding: 56px 24px; display: flex; flex-direction: column; align-items: center; gap: 12px; text-align: center"><h2 style="margin: 0; font-size: 16px; line-height: 24px; font-weight: 600">No requests yet</h2><p style="margin: 0; ${muted}">Start the application or its tests with the collector.</p><a href="#live" style="display: inline-flex; align-items: center; min-height: 32px; padding: 0 12px; border-radius: 6px; background: #3554f0; color: #ffffff; font-weight: 500">Connect</a></section>`;
const none='class Component extends DCLogic {\n  renderVals() { return {}; }\n}';
const B={};let O=[];const add=(f,t,x,y,w,h,html,extra={})=>{fs.writeFileSync(out+f,html);B[f]={x,y,w,h,title:t,...extra};O.push(f)};
const fill={expand:'fill',is_interactive:true};
add('Main.dc.html','Live',0,0,1440,820,page('Live',1440,820,shell(liveLink,desk),logic(null)),fill);
add('Endpoint.dc.html','Live, endpoint open',1520,0,1440,900,page('Live, endpoint open',1440,900,shell(liveLink,desk),logic('owners')),fill);
add('Phone.dc.html','Live, phone',3040,0,390,1090,page('Live on a phone',390,1090,phone,logic(null)),{is_interactive:true});
add('Empty.dc.html','Live, no data yet',0,940,1440,420,page('Live, no data yet',1440,420,shell(offLink,empty,false),none),{expand:'fill'});
const notes={
 need:{x:1520,y:1020,w:440,text:'Чего сейчас нет в данных\n\n1. Полное время ответа и серая часть «Application». Сейчас собирается только время SQL.\n2. Эндпоинты без SQL, например GET /oups.\n3. Фильтр Source: приложение или тесты.\n\nВсё это добавляется в коллектор. За прошлые дни будет только время базы.',fill:'orange'},
 have:{x:2000,y:1020,w:440,text:'Что уже есть\n\nВремя SQL по каждому запросу за всё время, связь эндпоинта с проблемами и предложениями, поток Live.',fill:'green'}};
let idx;try{idx=JSON.parse(fs.readFileSync(out+'canvas.json'))}catch{idx={v:3,createdOnFiles:{v:1,at:new Date().toISOString()},title:'Live page: endpoint analytics',launch:{view:'canvas'},pages:[],designSystems:[]}}
idx.boards=B;idx.order=O;idx.notes=notes;fs.writeFileSync(out+'canvas.json',JSON.stringify(idx,null,1));
