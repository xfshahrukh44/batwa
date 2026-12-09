package com.example.dailybalance;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/** Local persistence. Preference file and original keys intentionally remain unchanged for upgrades. */
public class Store {
    private static final String PREF = "daily_balance_store";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    static boolean isSetup(Context c) { return prefs(c).getBoolean("setup", false); }
    static double balance(Context c) { return Double.longBitsToDouble(prefs(c).getLong("balance", Double.doubleToLongBits(0))); }
    static void setSetup(Context c, double opening) {
        // The opening amount establishes the balance; it must not be added to it a second time.
        prefs(c).edit().putBoolean("setup", true)
                .putLong("opening_balance", Double.doubleToLongBits(opening))
                .putLong("balance", Double.doubleToLongBits(opening)).apply();
        JSONArray old = transactions(c), next = new JSONArray();
        try {
            JSONObject item = new JSONObject(); item.put("id", "opening-balance"); item.put("createdAt", System.currentTimeMillis()); item.put("updatedAt", System.currentTimeMillis()); item.put("description", "Starting balance");
            item.put("amount", opening); item.put("time", System.currentTimeMillis()); item.put("tag", ""); next.put(item);
            for (int i = 0; i < old.length(); i++) next.put(old.getJSONObject(i));
        } catch (Exception ignored) {}
        prefs(c).edit().putString("transactions", next.toString()).putBoolean("opening_balance_migrated", true).apply();
    }

    /** Repairs the v1.1 setup bug once: the opening amount was written to balance and then added again. */
    static void migrateOpeningBalance(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("setup", false) || p.getBoolean("opening_balance_migrated", false)) return;
        JSONArray tx = transactions(c);
        for (int i = 0; i < tx.length(); i++) {
            JSONObject o = tx.optJSONObject(i);
            if (o != null && "Starting balance".equalsIgnoreCase(o.optString("description", ""))) {
                double opening = o.optDouble("amount", 0);
                double corrected = balance(c) - opening;
                p.edit().putLong("balance", Double.doubleToLongBits(corrected))
                        .putLong("opening_balance", Double.doubleToLongBits(opening))
                        .putBoolean("opening_balance_migrated", true).apply();
                return;
            }
        }
        p.edit().putLong("opening_balance", Double.doubleToLongBits(balance(c)))
                .putBoolean("opening_balance_migrated", true).apply();
    }

    static double openingBalance(Context c) {
        return Double.longBitsToDouble(prefs(c).getLong("opening_balance", Double.doubleToLongBits(balance(c))));
    }

    /** Changes the baseline by the difference, preserving all later expenses and credits. */
    static void changeOpeningBalance(Context c, double opening) {
        double oldOpening = openingBalance(c);
        double adjustedBalance = balance(c) + (opening - oldOpening);
        JSONArray old = transactions(c), next = new JSONArray();
        boolean updated = false;
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) continue;
            if (!updated && "Starting balance".equalsIgnoreCase(o.optString("description", ""))) {
                try { o.put("amount", opening); o.put("updatedAt", System.currentTimeMillis()); } catch (Exception ignored) {}
                updated = true;
            }
            next.put(o);
        }
        if (!updated) {
            try { JSONObject item = new JSONObject(); item.put("id","opening-balance"); item.put("createdAt",System.currentTimeMillis()); item.put("updatedAt",System.currentTimeMillis()); item.put("description", "Starting balance"); item.put("amount", opening); item.put("time", System.currentTimeMillis()); item.put("tag", ""); next.put(item); } catch (Exception ignored) {}
        }
        prefs(c).edit().putLong("opening_balance", Double.doubleToLongBits(opening))
                .putLong("balance", Double.doubleToLongBits(adjustedBalance))
                .putString("transactions", next.toString()).apply();
    }
    /** Add stable IDs to legacy rows without changing existing transaction data. */
    static synchronized JSONArray transactions(Context c) {
        JSONArray result;
        try { result = new JSONArray(prefs(c).getString("transactions", "[]")); }
        catch (Exception e) { result = new JSONArray(); }
        boolean changed = false;
        for (int i = 0; i < result.length(); i++) {
            JSONObject item = result.optJSONObject(i);
            if (item == null || !item.optString("id", "").trim().isEmpty()) continue;
            try {
                String stableId = "Starting balance".equalsIgnoreCase(item.optString("description",""))
                        ? "opening-balance" : UUID.randomUUID().toString();
                item.put("id", stableId);
                item.put("createdAt", item.optLong("time", System.currentTimeMillis()));
                item.put("updatedAt", System.currentTimeMillis());
                changed = true;
            } catch (Exception ignored) {}
        }
        if (changed) prefs(c).edit().putString("transactions", result.toString())
                .putBoolean("transaction_ids_migrated", true).apply();
        return result;
    }

    static JSONArray deletedTransactionTombstones(Context c) {
        try { return new JSONArray(prefs(c).getString("deleted_transaction_ids", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    static void recordRecentTag(Context c,String name){
        if(name==null||name.trim().isEmpty())return;
        String value=name.trim();
        JSONArray old;
        try{old=new JSONArray(prefs(c).getString("recent_tags","[]"));}catch(Exception e){old=new JSONArray();}
        JSONArray next=new JSONArray();next.put(value);
        for(int i=0;i<old.length()&&next.length()<5;i++){
            String existing=old.optString(i,"");
            if(!existing.isEmpty()&&!existing.equalsIgnoreCase(value))next.put(existing);
        }
        prefs(c).edit().putString("recent_tags",next.toString()).apply();
    }

    static java.util.List<String> recentTags(Context c){
        java.util.List<String> result=new java.util.ArrayList<>();
        JSONArray recent;
        try{recent=new JSONArray(prefs(c).getString("recent_tags","[]"));}catch(Exception e){recent=new JSONArray();}
        for(int i=0;i<recent.length();i++){
            String name=recent.optString(i,"");
            if(!name.isEmpty()&&hasTag(c,name))result.add(name);
        }
        return result;
    }

    private static void recordDeletedTransaction(Context c, String id) {
        if (id == null || id.isEmpty()) return;
        JSONArray deleted = deletedTransactionTombstones(c);
        try {
            JSONObject tombstone = new JSONObject();
            tombstone.put("id", id);
            tombstone.put("deletedAt", System.currentTimeMillis());
            deleted.put(tombstone);
            prefs(c).edit().putString("deleted_transaction_ids", deleted.toString()).apply();
        } catch (Exception ignored) {}
    }
    static void addTransaction(Context c, String description, double amount, long time) { addTransaction(c, description, amount, time, ""); }
    static void addTransaction(Context c, String description, double amount, long time, String tag) {
        recordRecentTag(c,tag);
        JSONArray old = transactions(c); JSONArray next = new JSONArray();
        try {
            JSONObject item = new JSONObject(); item.put("id", UUID.randomUUID().toString()); item.put("createdAt", System.currentTimeMillis()); item.put("updatedAt", System.currentTimeMillis()); item.put("description", description); item.put("amount", amount); item.put("time", time); item.put("tag", tag == null ? "" : tag.trim()); next.put(item);
            for (int i = 0; i < old.length(); i++) next.put(old.getJSONObject(i));
        } catch (Exception ignored) {}
        double newBalance = balance(c) + amount;
        prefs(c).edit().putLong("balance", Double.doubleToLongBits(newBalance)).putString("transactions", next.toString()).apply();
    }
    /** Update a transaction and apply only the amount difference to the running balance. */
    static void updateTransaction(Context c, int index, String description, double amount, long time, String tag) {
        recordRecentTag(c,tag);
        JSONArray old=transactions(c), next=new JSONArray();
        double delta=0;
        for(int i=0;i<old.length();i++){
            JSONObject item=old.optJSONObject(i);if(item==null)continue;
            if(i==index){
                delta=amount-item.optDouble("amount",0);
                try{item.put("description",description);item.put("amount",amount);item.put("time",time);item.put("tag",tag==null?"":tag.trim());item.put("updatedAt",System.currentTimeMillis());}catch(Exception ignored){}
            }
            next.put(item);
        }
        java.util.List<JSONObject> sorted=new java.util.ArrayList<>();
        for(int i=0;i<next.length();i++){JSONObject item=next.optJSONObject(i);if(item!=null)sorted.add(item);}
        java.util.Collections.sort(sorted,(a,b)->Long.compare(b.optLong("time",0),a.optLong("time",0)));
        JSONArray ordered=new JSONArray();for(JSONObject item:sorted)ordered.put(item);
        prefs(c).edit().putLong("balance",Double.doubleToLongBits(balance(c)+delta)).putString("transactions",ordered.toString()).apply();
    }

    /** Delete a transaction and reverse its contribution to the running balance. */
    static JSONObject deleteTransaction(Context c, int index) {
        JSONArray old=transactions(c), next=new JSONArray();double removed=0;JSONObject deletedItem=null;
        for(int i=0;i<old.length();i++){
            JSONObject item=old.optJSONObject(i);if(item==null)continue;
            if(i==index){removed=item.optDouble("amount",0);deletedItem=item;recordDeletedTransaction(c,item.optString("id",""));}else next.put(item);
        }
        prefs(c).edit().putLong("balance",Double.doubleToLongBits(balance(c)-removed)).putString("transactions",next.toString()).apply();
        return deletedItem;
    }

    /** Restore the exact transaction identity and balance contribution after an Undo action. */
    static synchronized void undoTransaction(Context c,JSONObject deletedItem){
        if(deletedItem==null)return;
        String id=deletedItem.optString("id","");
        if(id.isEmpty())return;
        JSONArray current=transactions(c),restored=new JSONArray();
        boolean alreadyPresent=false;
        for(int i=0;i<current.length();i++){
            JSONObject item=current.optJSONObject(i);if(item==null)continue;
            if(id.equals(item.optString("id","")))alreadyPresent=true;
            restored.put(item);
        }
        if(alreadyPresent)return;
        try{deletedItem.put("updatedAt",System.currentTimeMillis());}catch(Exception ignored){}
        restored.put(deletedItem);
        java.util.List<JSONObject> sorted=localTransactionsAsList(restored);
        java.util.Collections.sort(sorted,(a,b)->Long.compare(b.optLong("time",0),a.optLong("time",0)));
        JSONArray ordered=new JSONArray();for(JSONObject item:sorted)ordered.put(item);
        JSONArray tombstones=deletedTransactionTombstones(c),remaining=new JSONArray();
        for(int i=0;i<tombstones.length();i++){
            JSONObject tombstone=tombstones.optJSONObject(i);
            if(tombstone!=null&&!id.equals(tombstone.optString("id","")))remaining.put(tombstone);
        }
        prefs(c).edit().putString("transactions",ordered.toString())
                .putString("deleted_transaction_ids",remaining.toString())
                .putLong("balance",Double.doubleToLongBits(balance(c)+deletedItem.optDouble("amount",0))).apply();
    }

    static void renameTagInTransactions(Context c, String oldName, String newName) {
        JSONArray old=transactions(c), next=new JSONArray();
        for(int i=0;i<old.length();i++) try { JSONObject o=old.getJSONObject(i); if(o.optString("tag","").equalsIgnoreCase(oldName)){o.put("tag",newName);o.put("updatedAt",System.currentTimeMillis());} next.put(o); } catch(Exception ignored){}
        prefs(c).edit().putString("transactions",next.toString()).apply();
    }
    static void renameTag(Context c, String oldName, String newName, String icon) {
        JSONArray a=tags(c); boolean found=false;
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&o.optString("name").equalsIgnoreCase(oldName)){try{o.put("name",newName);o.put("icon",icon);o.put("updatedAt",System.currentTimeMillis());}catch(Exception ignored){}found=true;break;}}
        if(!found){try{JSONObject o=new JSONObject();o.put("name",newName);o.put("icon",icon);a.put(o);}catch(Exception ignored){}}
        prefs(c).edit().putString("tags",a.toString()).apply();
        renameTagInTransactions(c,oldName,newName);
    }
    static void clearTagFromTransactions(Context c, String name) {
        JSONArray old=transactions(c), next=new JSONArray();
        for(int i=0;i<old.length();i++) try { JSONObject o=old.getJSONObject(i); if(o.optString("tag","").equalsIgnoreCase(name)){o.put("tag","");o.put("updatedAt",System.currentTimeMillis());} next.put(o); } catch(Exception ignored){}
        prefs(c).edit().putString("transactions",next.toString()).apply();
    }
    static synchronized JSONArray tags(Context c) {
        JSONArray result;
        try { result = new JSONArray(prefs(c).getString("tags", "[]")); } catch(Exception e) { result = new JSONArray(); }
        boolean changed = false;
        for (int i=0;i<result.length();i++) {
            JSONObject item=result.optJSONObject(i);
            if(item==null || !item.optString("id","").trim().isEmpty()) continue;
            try { item.put("id",UUID.randomUUID().toString()); item.put("updatedAt",System.currentTimeMillis()); changed=true; }
            catch(Exception ignored) {}
        }
        if(changed) prefs(c).edit().putString("tags",result.toString()).putBoolean("tag_ids_migrated",true).apply();
        return result;
    }

    static JSONArray deletedTagTombstones(Context c) {
        try { return new JSONArray(prefs(c).getString("deleted_tag_ids", "[]")); }
        catch(Exception e) { return new JSONArray(); }
    }
    static String tagIcon(Context c, String name) {
        JSONArray a=tags(c); for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i); if(o!=null && o.optString("name").equalsIgnoreCase(name)) return o.optString("icon","🏷️");} return "🏷️";
    }
    static boolean hasTag(Context c,String name) { JSONArray a=tags(c); for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i); if(o!=null&&o.optString("name").equalsIgnoreCase(name.trim()))return true;} return false; }
    static void saveTag(Context c,String name,String icon) {
        name=name.trim(); JSONArray a=tags(c);
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i); if(o!=null&&o.optString("name").equalsIgnoreCase(name)){try{o.put("icon",icon);o.put("updatedAt",System.currentTimeMillis());}catch(Exception ignored){} prefs(c).edit().putString("tags",a.toString()).apply();return;}}
        try {JSONObject o=new JSONObject();o.put("id",UUID.randomUUID().toString());o.put("updatedAt",System.currentTimeMillis());o.put("name",name);o.put("icon",icon);a.put(o);}catch(Exception ignored){}
        prefs(c).edit().putString("tags",a.toString()).apply();
    }
    static void deleteTag(Context c,String name) {
        JSONArray a=tags(c), next=new JSONArray();
        for(int i=0;i<a.length();i++){
            JSONObject o=a.optJSONObject(i);
            if(o==null) continue;
            if(o.optString("name").equalsIgnoreCase(name)) {
                try {
                    JSONArray deleted=deletedTagTombstones(c);
                    JSONObject tombstone=new JSONObject();
                    tombstone.put("id",o.optString("id",""));
                    tombstone.put("deletedAt",System.currentTimeMillis());
                    deleted.put(tombstone);
                    prefs(c).edit().putString("deleted_tag_ids",deleted.toString()).apply();
                } catch(Exception ignored) {}
            } else next.put(o);
        }
        prefs(c).edit().putString("tags",next.toString()).apply();
        clearTagFromTransactions(c,name);
    }
    /** Merge cloud records additively. Existing local rows are never discarded unless a deletion tombstone exists. */
    static void markLastSyncSuccess(Context c,String uid,long time){
        if(uid==null||uid.isEmpty())return;
        prefs(c).edit().putLong("last_sync_success_"+uid,time).apply();
    }
    static long lastSyncSuccessAt(Context c,String uid){
        if(uid==null||uid.isEmpty())return 0;
        return prefs(c).getLong("last_sync_success_"+uid,0);
    }

    static boolean hasCompletedSync(Context c,String uid) {
        return prefs(c).getBoolean("sync_completed_"+uid,false);
    }
    static void markSyncComplete(Context c,String uid) {
        prefs(c).edit().putBoolean("sync_completed_"+uid,true).apply();
    }

    static synchronized void mergeCloudData(Context c, JSONArray cloudTransactions, JSONArray cloudTags,
            JSONArray cloudDeletedTransactions, JSONArray cloudDeletedTags, boolean preferCloudOnFirstSync) {
        JSONArray localTransactions=transactions(c), localTags=tags(c);
        java.util.Map<String,JSONObject> txMap=new java.util.LinkedHashMap<>();
        java.util.Map<String,JSONObject> tagMap=new java.util.LinkedHashMap<>();
        java.util.Set<String> deletedTx=new java.util.HashSet<>(), deletedTag=new java.util.HashSet<>();
        JSONArray allDeletedTx=deletedTransactionTombstones(c), allDeletedTags=deletedTagTombstones(c);
        for(int i=0;i<allDeletedTx.length();i++){JSONObject o=allDeletedTx.optJSONObject(i);if(o!=null&&!o.optString("id","").isEmpty())deletedTx.add(o.optString("id"));}
        for(int i=0;i<cloudDeletedTransactions.length();i++){JSONObject o=cloudDeletedTransactions.optJSONObject(i);if(o!=null&&!o.optString("id","").isEmpty()&&deletedTx.add(o.optString("id"))){allDeletedTx.put(o);}}
        for(int i=0;i<allDeletedTags.length();i++){JSONObject o=allDeletedTags.optJSONObject(i);if(o!=null&&!o.optString("id","").isEmpty())deletedTag.add(o.optString("id"));}
        for(int i=0;i<cloudDeletedTags.length();i++){JSONObject o=cloudDeletedTags.optJSONObject(i);if(o!=null&&!o.optString("id","").isEmpty()&&deletedTag.add(o.optString("id"))){allDeletedTags.put(o);}}
        for(int i=0;i<localTransactions.length();i++){JSONObject o=localTransactions.optJSONObject(i);if(o!=null)txMap.put(o.optString("id"),o);}
        for(int i=0;i<cloudTransactions.length();i++){JSONObject o=cloudTransactions.optJSONObject(i);if(o==null)continue;String id=o.optString("id","");if(id.isEmpty())continue;JSONObject old=txMap.get(id);if(old==null||o.optLong("updatedAt",0)>old.optLong("updatedAt",0))txMap.put(id,o);}
        // A restored transaction with a newer update timestamp supersedes an older cloud deletion tombstone.
        JSONArray activeDeletionTombstones=new JSONArray();
        for(int i=0;i<allDeletedTx.length();i++){
            JSONObject tombstone=allDeletedTx.optJSONObject(i);if(tombstone==null)continue;
            String id=tombstone.optString("id","");JSONObject candidate=txMap.get(id);
            if(candidate!=null&&candidate.optLong("updatedAt",0)>tombstone.optLong("deletedAt",0))continue;
            activeDeletionTombstones.put(tombstone);
        }
        allDeletedTx=activeDeletionTombstones;deletedTx.clear();
        for(int i=0;i<allDeletedTx.length();i++){JSONObject tombstone=allDeletedTx.optJSONObject(i);if(tombstone!=null&&!tombstone.optString("id","").isEmpty())deletedTx.add(tombstone.optString("id"));}
        double before=0,after=0;for(JSONObject o:localTransactionsAsList(localTransactions))before+=o.optDouble("amount",0);
        JSONArray mergedTx=new JSONArray();
        for(JSONObject o:txMap.values()){if(deletedTx.contains(o.optString("id","")))continue;mergedTx.put(o);after+=o.optDouble("amount",0);}
        for(int i=0;i<localTags.length();i++){JSONObject o=localTags.optJSONObject(i);if(o!=null)tagMap.put(o.optString("id"),o);}
        for(int i=0;i<cloudTags.length();i++){JSONObject o=cloudTags.optJSONObject(i);if(o==null)continue;String id=o.optString("id","");if(id.isEmpty()||deletedTag.contains(id))continue;JSONObject old=tagMap.get(id);if(old==null||preferCloudOnFirstSync||o.optLong("updatedAt",0)>old.optLong("updatedAt",0))tagMap.put(id,o);}
        JSONArray mergedTags=new JSONArray();for(JSONObject o:tagMap.values())if(!deletedTag.contains(o.optString("id","")))mergedTags.put(o);
        // Remove tag references for tags deleted on any device.
        for(int i=0;i<mergedTx.length();i++){JSONObject o=mergedTx.optJSONObject(i);if(o==null)continue;String tag=o.optString("tag","");for(int j=0;j<cloudDeletedTags.length();j++){JSONObject t=cloudDeletedTags.optJSONObject(j);if(t!=null&&t.optString("name","").equalsIgnoreCase(tag)){try{o.put("tag","");o.put("updatedAt",System.currentTimeMillis());}catch(Exception ignored){}}}}
        java.util.List<JSONObject> sortedTransactions=localTransactionsAsList(mergedTx);
        java.util.Collections.sort(sortedTransactions,(a,b)->Long.compare(b.optLong("time",0),a.optLong("time",0)));
        mergedTx=new JSONArray();for(JSONObject item:sortedTransactions)mergedTx.put(item);
        prefs(c).edit().putString("transactions",mergedTx.toString()).putString("tags",mergedTags.toString())
                .putString("deleted_transaction_ids",allDeletedTx.toString()).putString("deleted_tag_ids",allDeletedTags.toString())
                .putLong("balance",Double.doubleToLongBits(balance(c)+(after-before))).apply();
    }

    private static java.util.List<JSONObject> localTransactionsAsList(JSONArray array) {
        java.util.List<JSONObject> list=new java.util.ArrayList<>();
        for(int i=0;i<array.length();i++){JSONObject o=array.optJSONObject(i);if(o!=null)list.add(o);}
        return list;
    }

    static String money(double n) { return "PKR " + String.format(Locale.US, "%,.2f", n); }
    static String date(long millis) { return new SimpleDateFormat("dd-MMM-yy hh:mm a", Locale.US).format(new Date(millis)); }
    static double dailyAmount(Context c) { return Double.longBitsToDouble(prefs(c).getLong("daily_amount", Double.doubleToLongBits(0))); }
    static int dailyHour(Context c) { return prefs(c).getInt("daily_hour", 0); }
    static int dailyMinute(Context c) { return prefs(c).getInt("daily_minute", 0); }
    static boolean dailyEnabled(Context c) { return prefs(c).getBoolean("daily_enabled", false); }
    static void saveDaily(Context c, double amount, int hour, int minute) {
        prefs(c).edit().putLong("daily_amount", Double.doubleToLongBits(amount)).putInt("daily_hour", hour).putInt("daily_minute", minute).putBoolean("daily_enabled", true).apply();
    }
    static String lastCreditDate(Context c) { return prefs(c).getString("last_credit_date", ""); }
    static void setLastCreditDate(Context c, String date) { prefs(c).edit().putString("last_credit_date", date).apply(); }
}
