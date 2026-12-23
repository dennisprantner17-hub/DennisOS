package at.schichtwerk.tolino;
import android.content.*;
import org.json.*;
import java.util.*;

final class Store {
    final SharedPreferences prefs;
    final ArrayList<Engine.Profile> profiles=new ArrayList<Engine.Profile>();
    final JSONObject records;
    boolean configured,regional;
    int targetBasis=0,targetMinutes=9600,leaveEntitlement=0;
    String updateUrl="";
    Store(Context c){
        prefs=c.getSharedPreferences("schichtwerk",Context.MODE_PRIVATE);
        JSONObject root=new JSONObject();
        try{root=new JSONObject(prefs.getString("document","{}"));}catch(Exception e){}
        configured=root.optBoolean("configured",false);regional=root.optBoolean("regional",false);
        targetBasis=root.optInt("targetBasis",0);targetMinutes=root.optInt("targetMinutes",9600);leaveEntitlement=root.optInt("leaveEntitlement",0);
        updateUrl=root.optString("updateUrl","");
        JSONObject a=root.optJSONObject("records");records=a==null?new JSONObject():a;
        JSONArray list=root.optJSONArray("profiles");
        if(list!=null)for(int i=0;i<list.length();i++){JSONObject p=list.optJSONObject(i);if(p==null)continue;Engine.Profile x=new Engine.Profile();x.model=p.optInt("model",0);x.unit=p.optString("unit","—");x.ref=p.optLong("ref",Engine.reference(x.model));x.anchor=p.optLong("anchor",Long.MIN_VALUE);x.nth=p.optInt("nth",0);x.from=p.optLong("from",Long.MIN_VALUE);
            JSONArray s=p.optJSONArray("starts"),e=p.optJSONArray("ends");for(int t=0;t<7;t++){if(s!=null)x.starts[t]=s.optInt(t,Engine.START[t]);if(e!=null)x.ends[t]=e.optInt(t,Engine.END[t]);}profiles.add(x);}
        if(profiles.isEmpty())profiles.add(new Engine.Profile());sort();
    }
    void sort(){Collections.sort(profiles,new Comparator<Engine.Profile>(){public int compare(Engine.Profile a,Engine.Profile b){return a.from<b.from?-1:a.from>b.from?1:0;}});}
    Engine.Profile profile(long d){Engine.Profile res=profiles.get(0);for(Engine.Profile p:profiles)if(p.from<=d)res=p;return res;}
    void setProfile(Engine.Profile p){for(int i=profiles.size()-1;i>=0;i--)if(profiles.get(i).from==p.from)profiles.remove(i);profiles.add(p);sort();configured=true;save();}
    JSONObject entry(long d){JSONObject o=records.optJSONObject(Long.toString(d));return o==null?new JSONObject():o;}
    void saveEntry(long d,JSONObject o){try{records.put(Long.toString(d),o);save();}catch(Exception e){throw new IllegalStateException(e);}}
    String absence(long d){return entry(d).optString("absence","");}
    String note(long d){return entry(d).optString("note","");}
    ArrayList<Engine.Shift> shifts(long d,boolean ignoreAbsence){ArrayList<Engine.Shift> x=new ArrayList<Engine.Shift>();JSONObject o=entry(d);
        if(!ignoreAbsence&&!absence(d).isEmpty())return x;
        JSONArray disabled=o.optJSONArray("disabled");outer:for(Engine.Shift s:profile(d).base(d)){if(disabled!=null)for(int i=0;i<disabled.length();i++)if(s.id.equals(disabled.optString(i)))continue outer;x.add(s);}
        JSONArray a=o.optJSONArray("manual");if(a!=null)for(int i=0;i<a.length();i++){JSONObject v=a.optJSONObject(i);if(v==null)continue;int t=v.optInt("type",-1);if(t>=0&&t<7)x.add(new Engine.Shift(v.optString("id"),t,v.optInt("start"),v.optInt("end"),false));}
        Collections.sort(x,new Comparator<Engine.Shift>(){public int compare(Engine.Shift a,Engine.Shift b){return a.start-b.start;}});return x;
    }
    boolean isFree(long d){if(!shifts(d,false).isEmpty())return false;for(Engine.Shift s:shifts(d-1,false))if(s.end>1440)return false;return true;}
    void add(long d,int t,int start,int end){JSONObject o=entry(d);JSONArray a=o.optJSONArray("manual");if(a==null)a=new JSONArray();try{JSONObject s=new JSONObject();s.put("id",UUID.randomUUID().toString());s.put("type",t);s.put("start",start);s.put("end",end);a.put(s);o.put("manual",a);saveEntry(d,o);}catch(Exception e){throw new IllegalStateException(e);}}
    void remove(long d,Engine.Shift shift){JSONObject o=entry(d);try{if(shift.generated){JSONArray a=o.optJSONArray("disabled");if(a==null)a=new JSONArray();a.put(shift.id);o.put("disabled",a);}
        else{JSONArray a=o.optJSONArray("manual");JSONArray next=new JSONArray();if(a!=null)for(int i=0;i<a.length();i++){JSONObject s=a.optJSONObject(i);if(s!=null&&!s.optString("id").equals(shift.id))next.put(s);}o.put("manual",next);}saveEntry(d,o);}catch(Exception e){throw new IllegalStateException(e);}}
    void setAbsence(long a,long b,String val){if(b<a||b-a>3660)throw new IllegalArgumentException("Zeitraum ungültig");for(long d=a;d<=b;d++){JSONObject o=entry(d);try{o.put("absence",val);records.put(Long.toString(d),o);}catch(Exception e){throw new IllegalStateException(e);}}save();}
    void setNote(long d,String val){JSONObject o=entry(d);try{o.put("note",val);saveEntry(d,o);}catch(Exception e){throw new IllegalStateException(e);}}
    int target(long a,long b){if(targetBasis==0)return -1;if(targetBasis==1){int months=0;for(long d=Engine.first(a);d<=b;d=Engine.moveMonth(d,1))months++;return targetMinutes*months;}int days=0;for(long d=a;d<=b;d++)if(Engine.weekday(d)<=5&&Engine.holiday(d,regional).isEmpty())days++;return Math.round(targetMinutes*days/5f);}
    static class Summary{int work,credit,absence,overtime,count,free,weekends,holidays;int[] counts=new int[7];}
    Summary summary(long a,long b){
        Summary s=new Summary();
        // Union per civil day (start and previous-day overnight) prevents double-counting.
        for(long d=a;d<=b;d++){
            boolean[] used=new boolean[1440],credited=new boolean[1440],extra=new boolean[1440],abs=new boolean[1440];
            for(long x=d-1;x<=d;x++){for(Engine.Shift sh:shifts(x,true)){
                int start=(int)((x-d)*1440+sh.start),end=(int)((x-d)*1440+sh.end);
                for(int m=Math.max(0,start);m<Math.min(1440,end);m++){
                    if(!absence(x).isEmpty()){if(sh.type!=6){credited[m]=true;abs[m]=true;}}
                    else if(sh.type!=6){used[m]=true;credited[m]=true;if(sh.type==4)extra[m]=true;}
                }
            }}
            boolean any=false;for(int m=0;m<1440;m++){if(used[m]){s.work++;any=true;}if(credited[m])s.credit++;if(abs[m]&&!used[m])s.absence++;if(extra[m])s.overtime++;}
            if(!any)s.free++;for(Engine.Shift sh:shifts(d,false)){s.count++;s.counts[sh.type]++;long last=d+(sh.end-1)/1440;for(long x=d;x<=last;x++){if(Engine.weekday(x)>=6){s.weekends++;break;}}for(long x=d;x<=last;x++){if(!Engine.holiday(x,regional).isEmpty()){s.holidays++;break;}}}
        }return s;
    }
    String document(){try{JSONObject root=new JSONObject();root.put("schema","schichtwerk-tolino-1");root.put("configured",configured);root.put("regional",regional);root.put("targetBasis",targetBasis);root.put("targetMinutes",targetMinutes);root.put("leaveEntitlement",leaveEntitlement);root.put("updateUrl",updateUrl);root.put("records",records);JSONArray list=new JSONArray();for(Engine.Profile p:profiles){JSONObject v=new JSONObject();v.put("model",p.model);v.put("unit",p.unit);v.put("ref",p.ref);v.put("anchor",p.anchor);v.put("nth",p.nth);v.put("from",p.from);JSONArray s=new JSONArray(),e=new JSONArray();for(int i=0;i<7;i++){s.put(p.starts[i]);e.put(p.ends[i]);}v.put("starts",s);v.put("ends",e);list.put(v);}root.put("profiles",list);return root.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    void save(){prefs.edit().putString("document",document()).commit();}
}
