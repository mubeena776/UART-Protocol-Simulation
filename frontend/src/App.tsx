import { useCallback, useEffect, useState } from 'react';

type Template = {name:string;content:string};
type Result = {id:number;runId:string;timestamp:string;template:string;arrayNo:number;testCaseId:string;sent:string;received:string;expected:string;latencyMs:number;verdict:string;detail:string};
type Job = {id:string;status:string;template:string;mode:string;verdict?:string;error?:string};
const api = async <T,>(url:string, init?:RequestInit):Promise<T> => {
  const r=await fetch(url,init); const data=await r.json().catch(()=>({}));
  if(!r.ok) throw new Error((data as {error?:string}).error || `Request failed (${r.status})`);
  return data as T;
};
const fmt=(v:number)=>`${Number(v||0).toFixed(2)} ms`;
const nav=[['overview','Overview'],['run','Run test'],['templates','Templates'],['results','Results'],['sql','SQL explorer']] as const;

export default function App(){
 const [page,setPage]=useState<string>('overview');
 const [health,setHealth]=useState<'checking'|'online'|'offline'>('checking');
 const [templates,setTemplates]=useState<Template[]>([]);
 const [results,setResults]=useState<Result[]>([]);
 const [logs,setLogs]=useState<string[]>([]);
 const [ports,setPorts]=useState<{name:string;description:string}[]>([]);
 const [selectedPort,setSelectedPort]=useState('');
 const [selected,setSelected]=useState('');
 const [mode,setMode]=useState('loopback');
 const [job,setJob]=useState<Job|null>(null);
 const [error,setError]=useState('');
 const [busy,setBusy]=useState(false);
 const [editName,setEditName]=useState('');
 const [editContent,setEditContent]=useState('');
 const [newName,setNewName]=useState('');
 const [sql,setSql]=useState('SELECT id, created_at, template, test_case_id, verdict, latency_ms FROM results ORDER BY id DESC LIMIT 25');
 const [sqlData,setSqlData]=useState<{columns:string[];rows:(string|null)[][]}|null>(null);
 const [sqlError,setSqlError]=useState('');
 const [toast,setToast]=useState('');

 const refresh=useCallback(async()=>{
  try{
   await api('/api/health');setHealth('online');setError('');
   const [t,r,l,p]=await Promise.all([
    api<{templates:Template[]}>('/api/templates'),api<{results:Result[]}>('/api/results?limit=100'),
    api<{lines:string[]}>('/api/logs'),api<{ports:{name:string;description:string}[]}>('/api/ports')
   ]);
   setTemplates(t.templates);setResults(r.results);setLogs(Array.isArray(l.lines)?l.lines:[]);setPorts(p.ports);
   if(!selectedPort&&p.ports.length)setSelectedPort(p.ports[0].name);
   if(!selected&&t.templates.length){setSelected(t.templates[0].name);setEditName(t.templates[0].name);setEditContent(t.templates[0].content);}
  }catch(e){setHealth('offline');setError(e instanceof Error?e.message:'Cannot connect to API');}
 },[selected,selectedPort]);
 useEffect(()=>{refresh();const id=setInterval(refresh,5000);return()=>clearInterval(id)},[refresh]);
 useEffect(()=>{if(!job||!['queued','running'].includes(job.status))return;const id=setInterval(async()=>{try{const j=await api<Job>(`/api/jobs/${job.id}`);setJob(j);if(!['queued','running'].includes(j.status)){await refresh();setToast(`Test ${j.verdict||j.status.toUpperCase()}`);}}catch(e){setError(String(e));}},1000);return()=>clearInterval(id)},[job,refresh]);
 const selectedTemplate=templates.find(t=>t.name===selected);
 const passed=results.filter(r=>r.verdict==='PASS').length;
 const failed=results.filter(r=>r.verdict==='FAIL').length;
 const avg=results.length?results.reduce((a,r)=>a+r.latencyMs,0)/results.length:0;
 const latest=results.slice(0,8);
 const start=async()=>{if(!selected){setError('Choose a template first');return;}if(mode==='serial'&&!selectedPort){setError('Choose a detected serial port in Run test');setPage('run');return;}setError('');setBusy(true);try{const j=await api<Job>(`/api/runs?template=${encodeURIComponent(selected)}&mode=${mode}${mode==='serial'?`&port=${encodeURIComponent(selectedPort)}`:''}`,{method:'POST'});setJob(j);}catch(e){setError(e instanceof Error?e.message:'Could not start run');}finally{setBusy(false)}};
 const edit=(t:Template)=>{setSelected(t.name);setEditName(t.name);setEditContent(t.content);setPage('templates')};
 const save=async()=>{setError('');setBusy(true);try{await api(`/api/templates/${encodeURIComponent(editName)}`,{method:'PUT',headers:{'Content-Type':'text/plain'},body:editContent});await refresh();setToast('Template saved');}catch(e){setError(e instanceof Error?e.message:'Save failed');}finally{setBusy(false)}};
 const create=async()=>{const name=newName.endsWith('.properties')?newName:`${newName}.properties`;if(!newName.trim()){setError('Enter a template filename');return;}setBusy(true);try{await api(`/api/templates?name=${encodeURIComponent(name)}`,{method:'POST',headers:{'Content-Type':'text/plain'},body:`name=${name.replace('.properties','')}\nport=LOOPBACK\nbaud=9600\ndataBits=8\nparity=none\nstopBits=1\narraySize=4\nsend=12 34 56 78\nexpect=21 43 65 87\nverify=NIBBLE_SWAP\ndevice=NIBBLE_SWAP\ntimeoutMs=1000\n`});await refresh();setNewName('');setToast('Template created');}catch(e){setError(e instanceof Error?e.message:'Create failed');}finally{setBusy(false)}};
 const runSql=async()=>{setSqlError('');setSqlData(null);try{setSqlData(await api('/api/sql',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({query:sql})}));}catch(e){setSqlError(e instanceof Error?e.message:'Query failed')}};
 const exportCsv=()=>{window.location.href='/api/export'};
 const statusLabel=health==='online'?'API connected':health==='checking'?'Checking API':'API offline';
 return <div className="shell">
  <aside className="sidebar"><div className="brand"><div className="brand-mark">U</div><div><b>UART LAB</b><small>PROTOCOL TESTER</small></div></div>
   <div className="side-label">WORKSPACE</div><nav>{nav.map(([id,label])=><button key={id} className={page===id?'nav-item active':'nav-item'} onClick={()=>setPage(id)}><span className="nav-icon">{({overview:'▦',run:'▶',templates:'▤',results:'▥',sql:'⌘'} as Record<string,string>)[id]}</span>{label}</button>)}</nav>
   <div className="side-bottom"><div className="connection"><span className={health==='online'?'dot good':'dot bad'}/><div><b>{statusLabel}</b><small>127.0.0.1:8765</small></div></div><p>Local simulation & serial testing</p></div>
  </aside>
  <main className="main"><header className="topbar"><div className="crumb">UART TESTING <span>/</span> {page.toUpperCase()}</div><div className="top-actions"><span className="live-dot"/><span>LOCAL ENVIRONMENT</span><button className="icon-button" title="Refresh data" onClick={refresh}>↻</button></div></header>
   <div className="content">
    {error&&<div className="alert"><b>Notice</b> {error}<button onClick={()=>setError('')}>×</button></div>}
    {toast&&<div className="toast">{toast}<button onClick={()=>setToast('')}>×</button></div>}
    {page==='overview'&&<><div className="page-head"><div><div className="eyebrow">SYSTEM OVERVIEW</div><h1>UART test workspace</h1><p>Monitor protocol simulations, test execution and verification results.</p></div><button className="primary" onClick={()=>setPage('run')}>＋ New test run</button></div>
      <div className="stat-grid"><Stat label="TOTAL EXECUTIONS" value={results.length} note="Latest 100 records" icon="▥"/><Stat label="PASSED" value={passed} note={results.length?`${Math.round(passed/results.length*100)}% of loaded records`:'No runs yet'} icon="✓" good/><Stat label="FAILED" value={failed} note="Requires review" icon="!" warn/><Stat label="AVG. LATENCY" value={fmt(avg)} note="Across loaded records" icon="◷"/></div>
      <div className="panel-grid"><section className="panel"><div className="panel-head"><div><h2>Recent test results</h2><p>Latest UART array exchanges saved in SQLite</p></div><button className="text-button" onClick={()=>setPage('results')}>View all →</button></div><ResultsTable rows={latest}/></section>
       <section className="panel quick-panel"><div className="panel-head"><div><h2>Quick start</h2><p>Start with a simulation template</p></div></div><label>TEST TEMPLATE</label><select value={selected} onChange={e=>setSelected(e.target.value)}><option value="">Choose template</option>{templates.map(t=><option key={t.name}>{t.name}</option>)}</select><label>TRANSPORT MODE</label><div className="mode-toggle"><button className={mode==='loopback'?'chosen':''} onClick={()=>setMode('loopback')}>Loopback</button><button className={mode==='serial'?'chosen':''} onClick={()=>setMode('serial')}>Serial port</button></div><button className="primary full" onClick={start} disabled={busy||!!job&&['queued','running'].includes(job.status)}>▶ Run selected test</button>{job&&<div className="job-status"><span className="dot good"/><div><b>{job.status.toUpperCase()} {job.verdict?`· ${job.verdict}`:''}</b><small>{job.template}</small></div></div>}<div className="help-note">Loopback mode runs entirely on this laptop. No external UART hardware is required.</div></section></div>
      <section className="panel"><div className="panel-head"><div><h2>Available serial ports</h2><p>Detected by the Java serial-port service</p></div><span className="count">{ports.length} DETECTED</span></div>{ports.length?<div className="port-list">{ports.map(p=><div className="port" key={p.name}><span className="port-symbol">↔</span><div><b>{p.name}</b><small>{p.description}</small></div></div>)}</div>:<div className="empty-inline">No serial ports detected. You can still use loopback simulation.</div>}</section>
    </>}
    {page==='run'&&<><div className="page-head"><div><div className="eyebrow">EXECUTION CONTROL</div><h1>Run a test</h1><p>Choose a validated properties template and transport.</p></div></div><div className="run-layout"><section className="panel form-panel"><h2>Test configuration</h2><label>TEST TEMPLATE</label><select value={selected} onChange={e=>setSelected(e.target.value)}><option value="">Select a template</option>{templates.map(t=><option key={t.name}>{t.name}</option>)}</select>{selectedTemplate&&<div className="template-preview"><b>{selectedTemplate.name}</b><small>{selectedTemplate.content.split('\n').filter(x=>x.trim()&&!x.trim().startsWith('#')).length} configuration lines</small><pre>{selectedTemplate.content.split('\n').slice(0,12).join('\n')}</pre><button className="text-button" onClick={()=>edit(selectedTemplate)}>Edit template →</button></div>}<label>TRANSPORT</label><div className="transport-cards"><button className={mode==='loopback'?'transport selected':'transport'} onClick={()=>setMode('loopback')}><b>◎ Loopback simulation</b><small>Virtual device, no hardware needed</small></button><button className={mode==='serial'?'transport selected':'transport'} onClick={()=>setMode('serial')}><b>↔ Physical serial port</b><small>Use a connected UART adapter</small></button></div>{mode==='serial'&&<><label>SERIAL PORT</label><select value={selectedPort} onChange={e=>setSelectedPort(e.target.value)}><option value="">Choose detected port</option>{ports.map(p=><option key={p.name} value={p.name}>{p.name} — {p.description}</option>)}</select><div className="help-note">The selected port temporarily overrides the template's port value for this run.</div></>}<button className="primary full" disabled={busy||!selected||(mode==='serial'&&!selectedPort)||!!job&&['queued','running'].includes(job.status)} onClick={start}>▶ Start UART test</button></section><section className="panel"><h2>Execution status</h2>{job?<><div className="job-large"><span className={job.status==='completed'?'status-pass':job.status==='error'?'status-fail':'status-running'}>{job.verdict||job.status.toUpperCase()}</span><h3>{job.template}</h3><p>{job.mode==='loopback'?'Loopback simulation':'Serial transport'} · Job {job.id.slice(0,8)}</p>{job.error&&<div className="alert">{job.error}</div>}</div></>:<div className="empty-state"><div className="empty-icon">▶</div><b>No active execution</b><p>Start a test to see its current state here.</p></div>}<div className="divider"/><h3 className="subhead">Latest communication logs</h3><LogView lines={logs.slice(-12)}/></section></div></>}
    {page==='templates'&&<><div className="page-head"><div><div className="eyebrow">CONFIGURATION</div><h1>Test templates</h1><p>Edit UART properties files. Changes are validated by the Java engine before saving.</p></div></div><div className="template-layout"><section className="panel template-list"><div className="panel-head"><h2>Saved templates</h2><span className="count">{templates.length}</span></div>{templates.map(t=><button key={t.name} className={selected===t.name?'template-row selected':'template-row'} onClick={()=>edit(t)}><span>▤</span><div><b>{t.name}</b><small>Properties configuration</small></div><span>›</span></button>)}<div className="create-template"><label>NEW TEMPLATE FILE</label><input placeholder="example.properties" value={newName} onChange={e=>setNewName(e.target.value)}/><button className="secondary full" onClick={create} disabled={busy}>＋ Create template</button></div></section><section className="panel editor-panel"><div className="panel-head"><div><h2>Template editor</h2><p>Plain-text Java properties format</p></div><button className="primary" onClick={save} disabled={busy||!editName}>Save changes</button></div><label>FILE NAME</label><input value={editName} onChange={e=>setEditName(e.target.value)} disabled={!!selectedTemplate}/><label>CONFIGURATION</label><textarea className="code-editor" spellCheck={false} value={editContent} onChange={e=>setEditContent(e.target.value)} placeholder="# Add UART template properties here"/><div className="help-note">Required fields include port, baud, dataBits, parity, stopBits, send, expect, verify and timeoutMs. The Java Template loader performs final validation.</div></section></div></>}
    {page==='results'&&<><div className="page-head"><div><div className="eyebrow">PERSISTED TEST DATA</div><h1>Test results</h1><p>Recorded UART exchanges from the SQLite results database.</p></div><button className="secondary" onClick={exportCsv}>↓ Export CSV</button></div><section className="panel"><div className="panel-head"><div><h2>Execution history</h2><p>Most recent 100 result records</p></div><span className="count">{results.length} RECORDS</span></div><ResultsTable rows={results} detailed/></section></>}
    {page==='sql'&&<><div className="page-head"><div><div className="eyebrow">DATABASE TOOLS</div><h1>SQL explorer</h1><p>Run bounded, read-only queries against the UART results database.</p></div></div><section className="panel sql-panel"><div className="panel-head"><div><h2>Query editor</h2><p>SELECT, safe introspection PRAGMAs and EXPLAIN SELECT are supported.</p></div><span className="readonly">READ ONLY</span></div><textarea className="sql-editor" spellCheck={false} value={sql} onChange={e=>setSql(e.target.value)}/><div className="sql-actions"><span>Maximum 200 rows · 3 second query timeout</span><button className="primary" onClick={runSql}>▶ Run query</button></div>{sqlError&&<div className="alert">{sqlError}</div>}{sqlData&&<div className="sql-output"><div className="output-title">QUERY RESULT · {sqlData.rows.length} ROWS</div><div className="table-wrap"><table><thead><tr>{sqlData.columns.map(c=><th key={c}>{c}</th>)}</tr></thead><tbody>{sqlData.rows.map((r,i)=><tr key={i}>{r.map((v,j)=><td key={j}>{v??'NULL'}</td>)}</tr>)}</tbody></table></div></div>}</section><div className="help-note sql-help">Safety: the backend opens SQLite in read-only mode, enables query_only, rejects comments and write statements, and limits returned rows.</div></>}
   </div>
  </main>
 </div>
}
function Stat({label,value,note,icon,good,warn}:{label:string;value:string|number;note:string;icon:string;good?:boolean;warn?:boolean}){return <div className="stat"><div className="stat-top"><span>{label}</span><i className={good?'green':warn?'amber':''}>{icon}</i></div><strong>{value}</strong><small>{note}</small></div>}
function ResultsTable({rows,detailed=false}:{rows:Result[];detailed?:boolean}){return <div className="table-wrap">{rows.length?<table><thead><tr><th>CASE ID</th><th>TEMPLATE</th><th>ARRAY</th><th>SENT</th><th>RECEIVED</th>{detailed&&<th>EXPECTED</th>}<th>LATENCY</th><th>VERDICT</th></tr></thead><tbody>{rows.map(r=><tr key={r.id}><td className="mono">{r.testCaseId||`TC-${String(r.arrayNo).padStart(2,'0')}`}</td><td>{r.template}</td><td>{r.arrayNo}</td><td className="mono">{r.sent}</td><td className="mono">{r.received}</td>{detailed&&<td className="mono">{r.expected}</td>}<td>{fmt(r.latencyMs)}</td><td><span className={r.verdict==='PASS'?'pill pass':'pill fail'}>{r.verdict}</span></td></tr>)}</tbody></table>:<div className="empty-inline">No results recorded yet. Run a loopback test to populate the database.</div>}</div>}
function LogView({lines}:{lines:string[]}){return <div className="log-view">{lines.length?lines.map((l,i)=><div key={i}>{l}</div>):<span>No log entries available.</span>}</div>}
