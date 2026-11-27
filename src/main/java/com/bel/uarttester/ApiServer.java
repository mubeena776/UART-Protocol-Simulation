package com.bel.uarttester;

import com.fazecast.jSerialComm.SerialPort;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/**
 * Localhost-only HTTP adapter for the existing UART engine.
 * The CLI remains the primary entry point and is not changed.
 */
public final class ApiServer {
    private static final Path ROOT = Paths.get(".").toAbsolutePath().normalize();
    private static final Path TEMPLATES = ROOT.resolve("templates").normalize();
    private static final Path DATA = ROOT.resolve("data").normalize();
    private static final Path LOGS = ROOT.resolve("logs").normalize();
    private static final Path DB = DATA.resolve("results.db");
    private static final ExecutorService RUNS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "uart-api-runner"); t.setDaemon(true); return t;
    });
    private static final Map<String, Map<String,Object>> JOBS = new ConcurrentHashMap<>();
    private static volatile boolean running = false;

    private ApiServer() {}

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8765;
        Files.createDirectories(TEMPLATES);
        Files.createDirectories(DATA);
        Files.createDirectories(LOGS);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 32);
        server.createContext("/api/", ApiServer::handle);
        server.setExecutor(Executors.newFixedThreadPool(6));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(1); RUNS.shutdownNow();
        }));
        server.start();
        System.out.println("UART API listening at http://127.0.0.1:" + port);
    }

    private static void handle(HttpExchange x) throws IOException {
        try {
            String method = x.getRequestMethod();
            String path = x.getRequestURI().getPath();
            if ("OPTIONS".equals(method)) { send(x, 204, ""); return; }
            if (!path.startsWith("/api/")) { sendError(x,404,"Not found"); return; }
            if (path.equals("/api/health") && method.equals("GET")) {
                sendJson(x,200,obj("status","ok","service","UART Protocol Tester API","time",Instant.now().toString())); return;
            }
            if (path.equals("/api/templates") && method.equals("GET")) { templates(x); return; }
            if (path.equals("/api/templates") && method.equals("POST")) { saveTemplate(x,null); return; }
            if (path.startsWith("/api/templates/")) {
                String name = decode(path.substring("/api/templates/".length()));
                if (!safeName(name)) { sendError(x,400,"Invalid template name"); return; }
                if (method.equals("GET")) { template(x,name); return; }
                if (method.equals("PUT")) { saveTemplate(x,name); return; }
            }
            if (path.equals("/api/ports") && method.equals("GET")) {
                List<Object> ports = new ArrayList<>();
                for (SerialPort p : SerialPort.getCommPorts()) ports.add(obj("name",p.getSystemPortName(),"description",p.getDescriptivePortName()));
                sendJson(x,200,obj("ports",ports)); return;
            }
            if (path.equals("/api/runs") && method.equals("POST")) { startRun(x); return; }
            if (path.startsWith("/api/jobs/") && method.equals("GET")) {
                String id=decode(path.substring("/api/jobs/".length()));
                Map<String,Object> job=JOBS.get(id);
                if(job==null) sendError(x,404,"Job not found"); else sendJson(x,200,job);
                return;
            }
            if (path.equals("/api/results") && method.equals("GET")) { results(x); return; }
            if (path.equals("/api/logs") && method.equals("GET")) { logs(x); return; }
            if (path.equals("/api/sql") && method.equals("POST")) { sql(x); return; }
            if (path.equals("/api/export") && method.equals("GET")) { export(x); return; }
            sendError(x,404,"Unknown API endpoint");
        } catch (IllegalArgumentException e) { sendError(x,400,e.getMessage()); }
          catch (Exception e) { e.printStackTrace(System.err); sendError(x,500,"Request failed: "+safeMessage(e)); }
    }

    private static void templates(HttpExchange x) throws Exception {
        List<Object> out=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(TEMPLATES,"*.properties")) {
            for(Path p:ds) out.add(obj("name",p.getFileName().toString(),"content",Files.readString(p)));
        }
        out.sort(Comparator.comparing(o -> ((Map<?,?>)o).get("name").toString()));
        sendJson(x,200,obj("templates",out));
    }
    private static void template(HttpExchange x,String name) throws Exception {
        Path p=templatePath(name);
        if(!Files.isRegularFile(p)) {sendError(x,404,"Template not found");return;}
        sendJson(x,200,obj("name",name,"content",Files.readString(p)));
    }
    private static void saveTemplate(HttpExchange x,String existing) throws Exception {
        String name=existing;
        String body=readBody(x,65536);
        if(existing==null) {
            String q=x.getRequestURI().getRawQuery();
            Map<String,String> params=parseQuery(q);
            name=params.get("name");
        }
        if(!safeName(name)) throw new IllegalArgumentException("Provide a filename ending in .properties");
        // Parse before writing so malformed templates never replace a valid file.
        Path tmp=Files.createTempFile(TEMPLATES,".validate-",".properties");
        try {
            Files.writeString(tmp,body,StandardCharsets.UTF_8);
            Template.load(tmp.toString());
            Path target=templatePath(name);
            Files.writeString(target,body,StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
            sendJson(x,200,obj("saved",true,"name",name));
        } finally { Files.deleteIfExists(tmp); }
    }
    private static void startRun(HttpExchange x) throws Exception {
        Map<String,String> q=parseQuery(x.getRequestURI().getRawQuery());
        String name=q.get("template");
        if(!safeName(name)) throw new IllegalArgumentException("Invalid template filename");
        Path p=templatePath(name);
        if(!Files.isRegularFile(p)) {sendError(x,404,"Template not found");return;}
        String mode=q.getOrDefault("mode","loopback");
        if(!mode.equals("loopback") && !mode.equals("serial")) throw new IllegalArgumentException("Mode must be loopback or serial");
        String selectedPort=q.get("port");
        if(mode.equals("serial")) {
            boolean found=Arrays.stream(SerialPort.getCommPorts()).anyMatch(sp -> sp.getSystemPortName().equals(selectedPort));
            if(!found) throw new IllegalArgumentException("Choose a currently detected serial port");
        }
        if(running) {sendError(x,409,"A test is already running");return;}
        running=true; // Reserve the single-run slot before queuing work.
        String id=UUID.randomUUID().toString();
        Map<String,Object> job=new ConcurrentHashMap<>();
        job.put("id",id); job.put("status","queued"); job.put("template",name); job.put("mode",mode);
        if(selectedPort!=null) job.put("port",selectedPort);
        job.put("createdAt",Instant.now().toString());
        if(JOBS.size()>=250) {
            String oldest=JOBS.entrySet().stream()
                .filter(e -> !Set.of("queued","running").contains(String.valueOf(e.getValue().get("status"))))
                .min(Comparator.comparing(e -> String.valueOf(e.getValue().get("createdAt"))))
                .map(Map.Entry::getKey).orElse(null);
            if(oldest!=null) JOBS.remove(oldest);
        }
        JOBS.put(id,job);
        RUNS.submit(() -> {
            job.put("status","running"); job.put("startedAt",Instant.now().toString());
            try {
                Template template;
                if(mode.equals("serial")) {
                    Properties properties=new Properties();
                    try(Reader reader=Files.newBufferedReader(p,StandardCharsets.UTF_8)){properties.load(reader);}
                    properties.setProperty("port",selectedPort);
                    template=new Template(properties,p.toString());
                } else template=Template.load(p.toString());
                boolean pass=Main.run(template,mode.equals("loopback"),ROOT.toString());
                job.put("status","completed"); job.put("verdict",pass?"PASS":"FAIL");
            } catch(Exception e) { job.put("status","error"); job.put("error",safeMessage(e)); }
            finally { running=false; job.put("finishedAt",Instant.now().toString()); }
        });
        sendJson(x,202,job);
    }
    private static void results(HttpExchange x) throws Exception {
        Map<String,String> q=parseQuery(x.getRequestURI().getRawQuery());
        int limit=boundedInt(q.get("limit"),100,1,500);
        int offset=boundedInt(q.get("offset"),0,0,1000000);
        List<Object> rows=new ArrayList<>();
        if(Files.exists(DB)) try(Connection c=readOnlyDb(); PreparedStatement ps=c.prepareStatement(
                "SELECT id,run_id,created_at,template,array_no,test_case_id,sent,received,expected,latency_ms,verdict,detail FROM results ORDER BY id DESC LIMIT ? OFFSET ?")) {
            ps.setInt(1,limit); ps.setInt(2,offset);
            try(ResultSet rs=ps.executeQuery()) {
                while(rs.next()) rows.add(obj("id",rs.getInt("id"),"runId",rs.getString("run_id"),"timestamp",rs.getString("created_at"),
                    "template",rs.getString("template"),"arrayNo",rs.getInt("array_no"),"testCaseId",rs.getString("test_case_id"),
                    "sent",rs.getString("sent"),"received",rs.getString("received"),"expected",rs.getString("expected"),
                    "latencyMs",rs.getDouble("latency_ms"),"verdict",rs.getString("verdict"),"detail",rs.getString("detail")));
            }
        }
        sendJson(x,200,obj("results",rows,"limit",limit,"offset",offset));
    }
    private static void logs(HttpExchange x) throws Exception {
        Path p=TestLog.runLogPath(ROOT.toString()).equals("")?LOGS.resolve("run.log"):Paths.get(TestLog.runLogPath(ROOT.toString()));
        String content=Files.exists(p)?Files.readString(p):"";
        String[] lines=content.split("\\R");
        int from=Math.max(0,lines.length-300);
        sendJson(x,200,obj("lines",Arrays.asList(Arrays.copyOfRange(lines,from,lines.length)),"file",p.getFileName().toString()));
    }
    private static void sql(HttpExchange x) throws Exception {
        Map<String,Object> body=parseJson(readBody(x,8192));
        String query=String.valueOf(body.getOrDefault("query",""));
        String clean=Main.validateReadOnlyQuery(query);
        List<String> columns=new ArrayList<>(); List<Object> rows=new ArrayList<>();
        if(!Files.exists(DB)) {sendJson(x,200,obj("columns",columns,"rows",rows));return;}
        try(Connection c=readOnlyDb(); Statement s=c.createStatement()) {
            s.setQueryTimeout(3);
            try(ResultSet rs=s.executeQuery(clean)) {
                ResultSetMetaData md=rs.getMetaData();
                for(int i=1;i<=md.getColumnCount();i++) columns.add(md.getColumnLabel(i));
                int n=0;
                while(rs.next() && n++<200) {
                    List<Object> row=new ArrayList<>();
                    for(int i=1;i<=columns.size();i++) row.add(rs.getString(i));
                    rows.add(row);
                }
            }
        }
        sendJson(x,200,obj("columns",columns,"rows",rows,"truncated",rows.size()==200));
    }
    private static void export(HttpExchange x) throws Exception {
        if(!Files.exists(DB)) {sendError(x,404,"No results database exists yet");return;}
        Path csv=Files.createTempFile("uart-results-",".csv");
        try {
            ResultStore.exportCsv(DB,csv);
            byte[] bytes=Files.readAllBytes(csv);
            x.getResponseHeaders().set("Content-Type","text/csv; charset=utf-8");
            x.getResponseHeaders().set("Content-Disposition","attachment; filename=\"uart-results.csv\"");
            x.sendResponseHeaders(200,bytes.length); x.getResponseBody().write(bytes);
        } finally {Files.deleteIfExists(csv);x.close();}
    }
    private static Connection readOnlyDb() throws SQLException {
        String uri=DB.toAbsolutePath().toUri().toString();
        Connection c=DriverManager.getConnection("jdbc:sqlite:"+DB.toAbsolutePath(),new org.sqlite.SQLiteConfig(){{setReadOnly(true);}}.toProperties());
        
        try(Statement s=c.createStatement()){s.execute("PRAGMA query_only=ON");}
        return c;
    }
    private static Path templatePath(String name) throws IOException {
        Path p=TEMPLATES.resolve(name).normalize();
        if(!p.getParent().equals(TEMPLATES)) throw new IllegalArgumentException("Invalid template path");
        return p;
    }
    private static boolean safeName(String n) {
        return n!=null && n.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.properties") && !n.contains("..");
    }
    private static String readBody(HttpExchange x,int max) throws IOException {
        byte[] b=x.getRequestBody().readNBytes(max+1);
        if(b.length>max) throw new IllegalArgumentException("Request body too large");
        return new String(b,StandardCharsets.UTF_8);
    }
    private static int boundedInt(String s,int d,int min,int max) {
        if(s==null)return d; try {int v=Integer.parseInt(s);if(v<min||v>max)throw new IllegalArgumentException("Number out of range");return v;}
        catch(NumberFormatException e){throw new IllegalArgumentException("Invalid number");}
    }
    private static String decode(String s){return URLDecoder.decode(s,StandardCharsets.UTF_8);}
    private static Map<String,String> parseQuery(String s) {
        Map<String,String> m=new HashMap<>(); if(s==null)return m;
        for(String part:s.split("&")){String[] a=part.split("=",2);m.put(decode(a[0]),a.length>1?decode(a[1]):"");} return m;
    }
    // Small strict JSON parser for the single string property used by POST /sql.
    private static Map<String,Object> parseJson(String s) {
        Map<String,Object> m=new HashMap<>(); java.util.regex.Matcher x=java.util.regex.Pattern.compile("\"query\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(s);
        if(x.find()) {String v=x.group(1).replace("\\n","\n").replace("\\r","\r").replace("\\t","\t").replace("\\\"","\"").replace("\\\\","\\");m.put("query",v);}
        return m;
    }
    private static Map<String,Object> obj(Object... kv) {
        Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i+1<kv.length;i+=2)m.put(String.valueOf(kv[i]),kv[i+1]);return m;
    }
    private static String json(Object v) {
        if(v==null)return "null"; if(v instanceof Number||v instanceof Boolean)return v.toString();
        if(v instanceof Map){List<String>a=new ArrayList<>();((Map<?,?>)v).forEach((k,val)->a.add(json(k.toString())+":"+json(val)));return "{"+String.join(",",a)+"}";}
        if(v instanceof Iterable){List<String>a=new ArrayList<>();for(Object e:(Iterable<?>)v)a.add(json(e));return "["+String.join(",",a)+"]";}
        String s=v.toString();return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t")+"\"";
    }
    private static void sendJson(HttpExchange x,int status,Object v)throws IOException{x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");send(x,status,json(v));}
    private static void sendError(HttpExchange x,int status,String msg)throws IOException{sendJson(x,status,obj("error",msg));}
    private static void send(HttpExchange x,int status,String s)throws IOException{
        x.getResponseHeaders().set("Cache-Control","no-store");
        String origin=x.getRequestHeaders().getFirst("Origin");
        if("http://localhost:5173".equals(origin)||"http://127.0.0.1:5173".equals(origin)) x.getResponseHeaders().set("Access-Control-Allow-Origin",origin);
        x.getResponseHeaders().set("Access-Control-Allow-Methods","GET,POST,PUT,OPTIONS");
        x.getResponseHeaders().set("Access-Control-Allow-Headers","Content-Type");
        byte[] b=s.getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(status,b.length);x.getResponseBody().write(b);x.close();
    }
    private static String safeMessage(Exception e){return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
}
