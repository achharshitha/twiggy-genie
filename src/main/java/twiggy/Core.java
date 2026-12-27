package twiggy;
import com.fasterxml.jackson.databind.*;
import java.io.File;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.stereotype.Service;

@Service
public class Core {
  static final ObjectMapper JSON=new ObjectMapper();
  private final JdbcTemplate db;
  Core(JdbcTemplate db){this.db=db;seed();}

  static Map<String,Object> m(Object... kv){var r=new LinkedHashMap<String,Object>();for(int i=0;i<kv.length;i+=2)r.put((String)kv[i],kv[i+1]);return r;}
  static IllegalArgumentException fail(String s){return new IllegalArgumentException(s);}
  static String json(Object o){try{return JSON.writeValueAsString(o);}catch(Exception e){throw new RuntimeException(e);}}
  @SuppressWarnings("unchecked") static Map<String,Object> map(String s){try{return JSON.readValue(s,Map.class);}catch(Exception e){throw new RuntimeException(e);}}
  static double num(Object o,double d){try{return Double.parseDouble(String.valueOf(o));}catch(Exception e){return d;}}
  static Object pick(Map<String,Object> o,String... k){for(var x:k)if(o.get(x)!=null)return o.get(x);return null;}
  static List<String> list(Object v){
    if(v==null)return List.of();
    var parts=v instanceof List<?> l?l.stream().map(String::valueOf).toList():List.of(v.toString().split("[,;|]"));
    return parts.stream().map(s->s.trim().toLowerCase()).filter(s->!s.isEmpty()&&!s.equals("none")).toList();
  }
  static boolean yes(Object v){return v!=null&&List.of("true","1","yes","veg").contains(v.toString().toLowerCase());}

  // seed: field names are tolerant of common variants, check them against the dataset README
  @SuppressWarnings("unchecked") private List<Map<String,Object>> load(String n){
    try{var t=JSON.readTree(new File("data/"+n+".json"));if(!t.isArray())t=t.get(n);return JSON.convertValue(t,List.class);}
    catch(Exception e){throw new IllegalStateException("Put "+n+".json in data/",e);}
  }
  static Map<String,Object> dishFrom(Map<String,Object> d){
    var type=String.valueOf(pick(d,"veg_type","diet","veg_or_nonveg","type")).toLowerCase();
    var name=String.valueOf(d.get("name"));
    boolean veg=type.equals("null")?yes(pick(d,"veg","is_veg")):type.equals("veg");
    boolean egg=type.startsWith("egg")||name.toLowerCase().matches(".*\\b(egg|omelet).*")&&!name.toLowerCase().matches(".*(chicken|mutton|fish|prawn|keema).*");
    return m("id",String.valueOf(pick(d,"id","dish_id")),"restaurant_id",String.valueOf(d.get("restaurant_id")),"name",name,"price",num(d.get("price"),0),
            "veg",veg,"egg",egg,"jain",yes(pick(d,"jain","jain_friendly","is_jain_friendly")),"spice",String.valueOf(pick(d,"spice_level","spice")),
            "allergens",list(d.get("allergens")),"known",d.containsKey("allergens"),"prep",num(pick(d,"prep_minutes","prep_time","prep_time_min","prep_time_mins"),20));
  }
  private void seed(){
    if(db.queryForObject("SELECT COUNT(*) FROM restaurants",Integer.class)>0)return;
    for(var r:load("restaurants")){
      var x=m("id",String.valueOf(pick(r,"id","restaurant_id")),"name",r.get("name"),"city",r.get("city"),"cuisine",list(pick(r,"cuisine","cuisines")),
              "rating",num(r.get("rating"),0),"lat",num(pick(r,"lat","latitude"),0),"lng",num(pick(r,"lng","lon","longitude"),0),
              "open",pick(r,"is_open","open"),"opens",pick(r,"opening_time","opens_at"),"closes",pick(r,"closing_time","closes_at"));
      db.update("INSERT INTO restaurants VALUES(?,?)",x.get("id"),json(x));
    }
    for(var d:load("dishes")){var x=dishFrom(d);db.update("INSERT INTO dishes VALUES(?,?,?)",x.get("id"),x.get("restaurant_id"),json(x));}
  }

  // auth
  static String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes()));}catch(Exception e){throw new RuntimeException(e);}}
  String signup(String email,String password,Map<String,Object> p){
    var diet=String.valueOf(p.get("diet"));
    if(!List.of("veg","jain","eggetarian","nonveg").contains(diet))throw fail("Invalid diet");
    if(email==null||password==null||password.length()<8)throw fail("Email and 8+ character password required");
    var profile=m("diet",diet,"allergens",list(p.get("allergens")),"city",Objects.toString(p.get("city"),""),"address",Objects.toString(p.get("address"),""),"budget",num(p.get("budget"),500));
    db.update("INSERT INTO users(email,pass,profile) VALUES(?,?,?)",email,BCrypt.hashpw(password,BCrypt.gensalt()),json(profile));
    return token(db.queryForObject("SELECT id FROM users WHERE email=?",Long.class,email));
  }
  private String token(long id){var t=UUID.randomUUID().toString().replace("-","");db.update("INSERT INTO tokens VALUES(?,?,?)",sha(t),id,System.currentTimeMillis()+604800000L);return t;}
  String login(String email,String password){
    var r=db.queryForList("SELECT * FROM users WHERE email=?",email);
    if(r.isEmpty()||password==null||!BCrypt.checkpw(password,(String)r.get(0).get("pass")))throw fail("Wrong email or password");
    return token(((Number)r.get(0).get("id")).longValue());
  }
  Map<String,Object> user(String token){
    var r=db.queryForList("SELECT u.id,u.profile FROM tokens t JOIN users u ON u.id=t.user_id WHERE t.hash=? AND t.expires>?",sha(token),System.currentTimeMillis());
    if(r.isEmpty())return null;
    var u=map((String)r.get(0).get("profile"));u.put("id",r.get(0).get("id"));u.put("exclude",List.of());return u;
  }

  // guardrails
  static String norm(String a){return a.toLowerCase().trim().replaceAll("s$","");}
  static String violation(Map<String,Object> u,Map<String,Object> d){
    var banned=new ArrayList<>(list(u.get("allergens")));banned.addAll(list(u.get("exclude")));
    if(!banned.isEmpty()&&!yes(d.get("known")))return "has no allergen information";
    for(var a:list(d.get("allergens")))for(var b:banned)
      if(norm(a).contains(norm(b))||norm(b).equals("nut")&&a.matches(".*(nut|almond|cashew|pistachio).*"))return "contains "+a;
    var diet=String.valueOf(u.get("diet"));boolean veg=yes(d.get("veg"));
    if(diet.equals("veg")&&!veg)return "is not vegetarian";
    if(diet.equals("jain")&&!(veg&&yes(d.get("jain"))))return "is not Jain";
    if(diet.equals("eggetarian")&&!veg&&!yes(d.get("egg")))return "is not eggetarian";
    return null;
  }

  // commerce
  private Map<String,Object> row(String table,String id){
    var r=db.queryForList("SELECT data FROM "+table+" WHERE id=?",String.class,id);
    if(r.isEmpty())throw fail("Unknown id "+id);return map(r.get(0));
  }
  private List<Map<String,Object>> safe(Map<String,Object> u,String rid){
    return db.queryForList("SELECT data FROM dishes WHERE restaurant_id=?",String.class,rid).stream().map(Core::map).filter(d->violation(u,d)==null).toList();
  }
  static boolean open(Map<String,Object> r){
    if(r.get("open")!=null)return yes(r.get("open"));
    if(r.get("opens")==null||r.get("closes")==null)return true;
    var now=LocalTime.now(ZoneId.of("Asia/Kolkata"));
    var a=LocalTime.parse(r.get("opens").toString());var b=LocalTime.parse(r.get("closes").toString());
    return a.isBefore(b)?!now.isBefore(a)&&now.isBefore(b):!now.isBefore(a)||now.isBefore(b);
  }
  private double[] home(Map<String,Object> u){
    var city=String.valueOf(u.get("city"));
    var rs=db.queryForList("SELECT data FROM restaurants",String.class).stream().map(Core::map).filter(r->city.isEmpty()||city.equalsIgnoreCase(String.valueOf(r.get("city")))).toList();
    return new double[]{rs.stream().mapToDouble(r->num(r.get("lat"),0)).average().orElse(0),rs.stream().mapToDouble(r->num(r.get("lng"),0)).average().orElse(0)};
  }
  private Map<String,Object> view(Map<String,Object> d,Map<String,Object> r,double[] h){
    double km=111*Math.hypot(num(r.get("lat"),0)-h[0],(num(r.get("lng"),0)-h[1])*Math.cos(Math.toRadians(h[0])));
    return m("dish_id",d.get("id"),"name",d.get("name"),"price",d.get("price"),"spice",d.get("spice"),"eta_min",Math.round(num(d.get("prep"),20)+km*3));
  }
  Object search(Map<String,Object> u,Map<String,Object> f){
    var h=home(u);var out=new ArrayList<Map<String,Object>>();
    var q=Objects.toString(f.get("query"),"").toLowerCase();var cuisine=Objects.toString(f.get("cuisine"),"").toLowerCase();var city=String.valueOf(u.get("city"));
    for(var s:db.queryForList("SELECT data FROM restaurants",String.class)){
      var r=map(s);
      if(!open(r)||num(r.get("rating"),0)<num(f.get("min_rating"),0)||!city.isEmpty()&&!city.equalsIgnoreCase(String.valueOf(r.get("city"))))continue;
      if(!cuisine.isEmpty()&&list(r.get("cuisine")).stream().noneMatch(c->c.contains(cuisine)))continue;
      var items=safe(u,(String)r.get("id")).stream()
              .filter(d->num(d.get("price"),0)<=num(f.get("max_price"),num(u.get("budget"),500))&&String.valueOf(d.get("name")).toLowerCase().contains(q))
              .filter(d->!yes(f.get("veg"))||yes(d.get("veg")))
              .filter(d->f.get("spice")==null||(f.get("spice").toString().matches("(?i)mild|low|1|2")?num(d.get("spice"),0)<=2:num(d.get("spice"),0)>=3))
              .map(d->view(d,r,h)).filter(d->num(d.get("eta_min"),0)<=num(f.get("max_eta_min"),1e9)).limit(5).toList();
      if(!items.isEmpty())out.add(m("restaurant_id",r.get("id"),"name",r.get("name"),"rating",r.get("rating"),"dishes",items));
    }
    out.sort(Comparator.comparingDouble((Map<String,Object> x)->num(x.get("rating"),0)).reversed());
    return m("restaurants",out.stream().limit(8).toList());
  }
  Object menu(Map<String,Object> u,String id){
    var r=row("restaurants",id);var h=home(u);
    return m("restaurant_id",id,"name",r.get("name"),"open",open(r),"dishes",safe(u,id).stream().map(d->view(d,r,h)).toList());
  }
  Map<String,Object> cart(Map<String,Object> u){
    var items=new ArrayList<Map<String,Object>>();double total=0;
    for(var c:db.queryForList("SELECT * FROM cart WHERE user_id=? ORDER BY dish_id",u.get("id"))){
      var d=row("dishes",(String)c.get("dish_id"));int qty=((Number)c.get("qty")).intValue();total+=num(d.get("price"),0)*qty;
      items.add(m("dish_id",d.get("id"),"name",d.get("name"),"price",d.get("price"),"qty",qty,"restaurant_id",d.get("restaurant_id")));
    }
    return m("items",items,"total",total);
  }
  @SuppressWarnings("unchecked") private List<Map<String,Object>> items(Map<String,Object> c){return (List<Map<String,Object>>)c.get("items");}
  Object add(Map<String,Object> u,String dishId,int qty){
    if(qty<0||qty>50)throw fail("qty must be 0 to 50");
    if(qty>0){
      var d=row("dishes",dishId);var why=violation(u,d);
      if(why!=null)throw fail("Blocked: "+d.get("name")+" "+why);
      if(!open(row("restaurants",(String)d.get("restaurant_id"))))throw fail("Restaurant is closed");
      if(items(cart(u)).stream().anyMatch(i->!i.get("restaurant_id").equals(d.get("restaurant_id"))))throw fail("Cart has another restaurant. Set those items to 0 first.");
      db.update("MERGE INTO cart KEY(user_id,dish_id) VALUES(?,?,?)",u.get("id"),dishId,qty);
    }else db.update("DELETE FROM cart WHERE user_id=? AND dish_id=?",u.get("id"),dishId);
    return cart(u);
  }
  private Map<String,Object> check(Map<String,Object> u){
    var c=cart(u);if(items(c).isEmpty())throw fail("Cart is empty");
    for(var i:items(c)){
      var why=violation(u,row("dishes",(String)i.get("dish_id")));if(why!=null)throw fail("Blocked: "+i.get("name")+" "+why);
      if(!open(row("restaurants",(String)i.get("restaurant_id"))))throw fail("Restaurant is closed");
    }
    return c;
  }
  Object preview(Map<String,Object> u){
    var c=check(u);var id=UUID.randomUUID().toString();
    db.update("INSERT INTO confirmations(id,user_id,snapshot,expires) VALUES(?,?,?,?)",id,u.get("id"),json(c),System.currentTimeMillis()+300000);
    var r=new LinkedHashMap<>(c);double t=num(c.get("total"),0);
    r.putAll(m("confirmation_id",id,"expires_in_s",300,"over_budget",t>num(u.get("budget"),500),"needs_high_value_confirmation",t>2000));return r;
  }
  synchronized Object place(Map<String,Object> u,String id,boolean highOk){
    var k=db.queryForList("SELECT * FROM confirmations WHERE id=? AND user_id=? AND used=0 AND expires>?",id,u.get("id"),System.currentTimeMillis());
    if(k.isEmpty())throw fail("Invalid or expired confirmation id. Call preview_order again.");
    var c=check(u);double total=num(c.get("total"),0);
    if(!json(c).equals(k.get(0).get("snapshot")))throw fail("Cart changed. Call preview_order again.");
    if(total>2000&&!(highOk&&((Number)k.get(0).get("warned")).intValue()==1)){
      db.update("UPDATE confirmations SET warned=1 WHERE id=?",id);
      throw fail("Total is above ₹2000. Ask the user again, then retry with confirm_high_value=true.");
    }
    var order=UUID.randomUUID().toString();
    db.update("UPDATE confirmations SET used=1 WHERE id=?",id);
    db.update("INSERT INTO orders VALUES(?,?,?,?,?)",order,u.get("id"),total,"PLACED",System.currentTimeMillis());
    db.update("DELETE FROM cart WHERE user_id=?",u.get("id"));
    return m("order_id",order,"status","PLACED","total",total);
  }
  Object track(Map<String,Object> u,String id){
    var r=db.queryForList("SELECT * FROM orders WHERE id=? AND user_id=?",id,u.get("id"));
    if(r.isEmpty())throw fail("Order not found");
    var status=(String)r.get(0).get("status");
    if(!status.equals("CANCELLED")){
      var steps=new String[]{"PLACED","ACCEPTED","PREPARING","OUT_FOR_DELIVERY","DELIVERED"};
      status=steps[(int)Math.min(4,(System.currentTimeMillis()-((Number)r.get(0).get("placed")).longValue())/30000)];
      db.update("UPDATE orders SET status=? WHERE id=?",status,id);
    }
    return m("order_id",id,"status",status,"total",r.get(0).get("total"));
  }
  @SuppressWarnings("unchecked") Object cancel(Map<String,Object> u,String id){
    var o=(Map<String,Object>)track(u,id);
    if(!List.of("PLACED","ACCEPTED").contains(o.get("status")))throw fail("Too late to cancel");
    db.update("UPDATE orders SET status='CANCELLED' WHERE id=?",id);o.put("status","CANCELLED");return o;
  }
}