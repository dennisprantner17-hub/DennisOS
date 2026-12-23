package de.dennis.dennisos;
import android.content.Context;
import android.content.SharedPreferences;

final class AqaraQuotaStore {
    private final SharedPreferences prefs;
    AqaraQuotaStore(Context c){prefs=c.getApplicationContext().getSharedPreferences("aqara_quota_local",Context.MODE_PRIVATE);}
    private int used(String month){return AqaraQuota.used(prefs.getString("month",""),prefs.getInt("count",0),month);}
    void recordAttempt(){
        synchronized(AqaraQuotaStore.class){
            String month=AqaraQuota.month(System.currentTimeMillis());
            prefs.edit().putString("month",month).putInt("count",AqaraQuota.increment(used(month))).commit();
        }
    }
    void seed(int baseline,String suppliedMonth){
        synchronized(AqaraQuotaStore.class){
            String month=AqaraQuota.month(System.currentTimeMillis());
            if(!suppliedMonth.isEmpty()&&!suppliedMonth.equals(month))return;
            prefs.edit().putString("month",month).putInt("count",AqaraQuota.seeded(used(month),baseline)).commit();
        }
    }
    AqaraQuota.Status status(){
        synchronized(AqaraQuotaStore.class){
            return AqaraQuota.status(prefs.getString("month",""),prefs.getInt("count",0),System.currentTimeMillis());
        }
    }
    int remaining(){return status().remaining;}
}
