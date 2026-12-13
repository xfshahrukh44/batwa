package com.example.dailybalance;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.GridLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.navigation.NavigationBarView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private LinearLayout root;
    private String currentScreen = "home";
    private int selectedHour = 0, selectedMinute = 0;
    private long rangeStart, rangeEnd;
    private int selectedSpendingPreset=1;
    private String homeSearchQuery = "";
    private GoogleSignInClient googleSignInClient;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private TextView syncStatusView;
    private boolean syncFailed=false;
    private static final int RC_GOOGLE_SIGN_IN = 9107;
    private int ink=0xFF18352B, muted=0xFF718078, green=0xFF26734D, bg=0xFFF4F8F4, red=0xFFBA4A45, line=0xFFE1EAE2, paleGreen=0xFFE4F2E7;
    private boolean darkMode;
    private boolean authenticationPassed=false;
    private boolean authenticationInProgress=false;
    private static boolean skipAuthenticationForThemeChange=false;

    @Override public void onCreate(Bundle b) {
        boolean useDarkTheme=getSharedPreferences("daily_balance_store",MODE_PRIVATE).getBoolean("dark_mode",false);
        setTheme(useDarkTheme?R.style.AppThemeDark:R.style.AppTheme);
        super.onCreate(b);
        applyThemeColors();
        GoogleSignInOptions signInOptions = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail().requestIdToken(getString(R.string.default_web_client_id)).build();
        googleSignInClient = GoogleSignIn.getClient(this, signInOptions);
        connectivityManager=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        networkCallback=new ConnectivityManager.NetworkCallback(){
            @Override public void onAvailable(Network network){runOnUiThread(()->syncIfSignedIn());}
            @Override public void onLost(Network network){runOnUiThread(()->refreshSyncStatus());}
        };
        updateSystemBars();
        Store.migrateOpeningBalance(this);
        if(skipAuthenticationForThemeChange){
            skipAuthenticationForThemeChange=false;
            authenticationPassed=true;
            openAppAfterAuthentication();
        }else authenticateApp();
    }

    private void authenticateApp(){
        if(authenticationPassed||authenticationInProgress)return;
        BiometricManager biometricManager=BiometricManager.from(this);
        int authenticators=BiometricManager.Authenticators.BIOMETRIC_STRONG|BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        int availability=biometricManager.canAuthenticate(authenticators);
        if(availability!=BiometricManager.BIOMETRIC_SUCCESS){
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Secure Batwa")
                    .setMessage("To protect your financial information, set up a fingerprint or a secure screen lock in Android settings before using Batwa.")
                    .setPositiveButton("Open security settings",(dialog,which)->{
                        try{startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));}catch(Exception ignored){}
                        finish();
                    })
                    .setNegativeButton("Exit",(dialog,which)->finish())
                    .setCancelable(false)
                    .show();
            return;
        }
        authenticationInProgress=true;
        java.util.concurrent.Executor executor=ContextCompat.getMainExecutor(this);
        BiometricPrompt prompt=new BiometricPrompt(this,executor,new BiometricPrompt.AuthenticationCallback(){
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){
                super.onAuthenticationSucceeded(result);
                authenticationInProgress=false;
                authenticationPassed=true;
                openAppAfterAuthentication();
            }
            @Override public void onAuthenticationError(int errorCode,CharSequence errString){
                super.onAuthenticationError(errorCode,errString);
                authenticationInProgress=false;
                Toast.makeText(MainActivity.this,"Batwa remains locked",Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        BiometricPrompt.PromptInfo promptInfo=new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Batwa")
                .setSubtitle("Authenticate to access your expenses")
                .setAllowedAuthenticators(authenticators)
                .build();
        prompt.authenticate(promptInfo);
    }

    private void openAppAfterAuthentication(){
        if(!Store.isSetup(this))showOpeningSetup();
        else{initRange();maybeCatchUp();showMain();}
    }
    private void applyThemeColors(){
        darkMode=Store.prefs(this).getBoolean("dark_mode",false);
        if(darkMode){ink=0xFFE5EFE8;muted=0xFFA4B2A9;green=0xFF8DCAA4;bg=0xFF101713;red=0xFFF28B82;line=0xFF2E4036;paleGreen=0xFF1D3828;}
        else{ink=0xFF18352B;muted=0xFF718078;green=0xFF26734D;bg=0xFFF4F8F4;red=0xFFBA4A45;line=0xFFE1EAE2;paleGreen=0xFFE4F2E7;}
    }
    private void updateSystemBars(){
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(darkMode?0:(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
    }
    private void toggleDarkMode(){
        Store.prefs(this).edit().putBoolean("dark_mode",!darkMode).apply();
        skipAuthenticationForThemeChange=true;
        recreate();
    }
    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String s,float size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));t.setFontFeatureSettings("kern");t.setIncludeFontPadding(false);return t;}
    private void animatePage(View view){if(view==null)return;view.setAlpha(0f);view.setTranslationY(dp(8));view.setScaleX(0.992f);view.setScaleY(0.992f);view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(170).setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();}
    private void animatePress(View view){view.animate().cancel();view.setScaleX(0.975f);view.setScaleY(0.975f);view.animate().scaleX(1f).scaleY(1f).setDuration(110).setInterpolator(new android.view.animation.OvershootInterpolator(1.15f)).start();}
    /** Fast, eased count-up used for balances and spending totals. */
    private void animateMoneyCount(TextView target,double amount){
        if(target==null)return;
        android.animation.ValueAnimator counter=android.animation.ValueAnimator.ofFloat(0f,1f);
        counter.setDuration(620L);
        counter.setInterpolator(new android.view.animation.DecelerateInterpolator(1.7f));
        counter.addUpdateListener(a->{float progress=(Float)a.getAnimatedValue();target.setText(Store.money(amount*progress));});
        counter.start();
    }
    /** A softly lit, raised icon surface gives native emoji a tactile, dimensional tile. */
    private android.graphics.drawable.GradientDrawable iconTileBackground(boolean positive){
        int top,bottom,stroke;
        if(darkMode){top=positive?0xFF355A43:0xFF583B39;bottom=positive?0xFF203B2C:0xFF392927;stroke=positive?0xFF496E55:0xFF70504D;}
        else{top=positive?0xFFF5FCF6:0xFFFFF5F3;bottom=positive?0xFFDCEDE0:0xFFF4E1DE;stroke=positive?0xFFD0E5D5:0xFFECD5D1;}
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
        d.setCornerRadius(dp(15));d.setStroke(dp(1),stroke);return d;
    }
    private void styleIconTile(TextView icon,boolean positive,int size){
        icon.setGravity(Gravity.CENTER);icon.setBackground(iconTileBackground(positive));icon.setElevation(dp(2));
        icon.setShadowLayer(0.6f,0f,dp(1),darkMode?0x66000000:0x220E3A25);
        icon.setPadding(dp(2),dp(2),dp(2),dp(2));
    }
    private android.graphics.drawable.GradientDrawable roundedBackground(int color,float radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private String greeting(){int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);return hour<12?"Good morning":hour<17?"Good afternoon":"Good evening";}
    private double[] currentMonthTotals(JSONArray transactions){double income=0,spent=0;Calendar month=Calendar.getInstance();month.set(Calendar.DAY_OF_MONTH,1);startDay(month);long start=month.getTimeInMillis();for(int i=0;i<transactions.length();i++){JSONObject o=transactions.optJSONObject(i);if(o==null||o.optLong("time",0)<start||"Starting balance".equalsIgnoreCase(o.optString("description","")))continue;double amount=o.optDouble("amount",0);if(amount>0)income+=amount;else spent+=Math.abs(amount);}return new double[]{income,spent};}
    private MaterialCardView metricCard(String label,double value,String foot,boolean income){MaterialCardView c=card();c.setRadius(dp(20));c.setCardElevation(0);c.setStrokeWidth(dp(1));c.setCardBackgroundColor(darkMode?0xFF1A241E:0xFFFFFFFF);LinearLayout body=column();pad(body,14,13,14,13);LinearLayout top=row();TextView marker=text(income?"+":"−",16,income?green:red);marker.setGravity(Gravity.CENTER);marker.setTypeface(null,1);marker.setBackground(roundedBackground(darkMode?(income?0xFF254432:0xFF472C2A):(income?0xFFE5F2E8:0xFFF9E9E7),24));top.addView(marker,new LinearLayout.LayoutParams(dp(28),dp(28)));TextView title=text(label,11,muted);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));title.setLetterSpacing(0.04f);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1);tp.leftMargin=dp(8);top.addView(title,tp);body.addView(top);TextView amount=text(Store.money(0),18,ink);amount.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));amount.setSingleLine(true);amount.setTextSize(18);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(11);body.addView(amount,ap);animateMoneyCount(amount,value);TextView note=text(foot,11,muted);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(3);body.addView(note,np);c.addView(body);return c;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void pad(View v,int a,int b,int c,int d){v.setPadding(dp(a),dp(b),dp(c),dp(d));}
    private MaterialButton button(String s){MaterialButton b=new MaterialButton(this);b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setCornerRadius(dp(16));b.setInsetTop(0);b.setInsetBottom(0);b.setElevation(0);b.setBackgroundTintList(ColorStateList.valueOf(darkMode?0xFF26362D:0xFFE8F0E9));b.setTextColor(ink);b.setStrokeColor(ColorStateList.valueOf(line));b.setStrokeWidth(dp(1));b.setRippleColor(ColorStateList.valueOf(darkMode?0x338DCAA4:0x3326734D));return b;}
    private void safeInsets(LinearLayout target,int horizontal,int top,int bottom){
        target.setOnApplyWindowInsetsListener((v,insets)->{
            int t=0,b=0;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.statusBars()|android.view.WindowInsets.Type.navigationBars());t=bars.top;b=bars.bottom;}
            else {t=dp(24);b=dp(24);}
            v.setPadding(dp(horizontal),t+dp(top),dp(horizontal),b+dp(bottom));
            return insets;
        });
        target.requestApplyInsets();
    }
    private MaterialCardView card(){MaterialCardView c=new MaterialCardView(this);c.setRadius(dp(24));c.setCardElevation(dp(1));c.setStrokeWidth(dp(1));c.setStrokeColor(line);c.setCardBackgroundColor(darkMode?0xFF1A241E:0xFFFFFFFF);c.setUseCompatPadding(false);return c;}
    private EditText field(String hint,boolean decimal){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setInputType(decimal?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);return e;}
    private Double number(String s){try{return Double.parseDouble(s.trim().replace(",",""));}catch(Exception e){return null;}}
    private void initRange(){Calendar c=Calendar.getInstance();c.set(Calendar.DAY_OF_MONTH,1);startDay(c);rangeStart=c.getTimeInMillis();c=Calendar.getInstance();endDay(c);rangeEnd=c.getTimeInMillis();}
    private void startDay(Calendar c){c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);}
    private void endDay(Calendar c){c.set(Calendar.HOUR_OF_DAY,23);c.set(Calendar.MINUTE,59);c.set(Calendar.SECOND,59);c.set(Calendar.MILLISECOND,999);}
    private String shortDate(long t){return new SimpleDateFormat("dd-MMM-yy",Locale.US).format(new Date(t));}

    private void showOpeningSetup(){
        LinearLayout box=column();box.setGravity(Gravity.CENTER);safeInsets(box,28,24,24);box.setBackgroundColor(bg);
        TextView title=text("Batwa",30,ink);title.setGravity(Gravity.CENTER);box.addView(title);
        TextView sub=text("Set your starting balance",15,muted);sub.setGravity(Gravity.CENTER);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(10);box.addView(sub,sp);
        EditText amount=field("Starting amount in PKR",true);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(28);box.addView(amount,ap);
        Button start=button("Get started");LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(16);box.addView(start,bp);
        start.setOnClickListener(v->{Double n=number(amount.getText().toString());if(n==null||n<0){amount.setError("Enter a valid amount");return;}Store.setSetup(this,n);initRange();showMain();});setContentView(box);
    }
    private void maybeCatchUp(){
        if(!Store.dailyEnabled(this))return;
        Calendar now=Calendar.getInstance(),due=(Calendar)now.clone();due.set(Calendar.HOUR_OF_DAY,Store.dailyHour(this));due.set(Calendar.MINUTE,Store.dailyMinute(this));due.set(Calendar.SECOND,0);due.set(Calendar.MILLISECOND,0);
        String today=new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(now.getTime());
        if(now.after(due)&&!today.equals(Store.lastCreditDate(this))){Store.addTransaction(this,"Daily income",Store.dailyAmount(this),System.currentTimeMillis());Store.setLastCreditDate(this,today);}Alarm.schedule(this);
    }
    private void pageBase(String screen,String title){currentScreen=screen;root=column();root.setBackgroundColor(bg);safeInsets(root,20,20,8);TextView heading=text(title,26,ink);heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));heading.setLetterSpacing(-0.02f);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.bottomMargin=dp(12);root.addView(heading,hp);}
    private void addNav(){
        BottomNavigationView nav=new BottomNavigationView(this);
        nav.setBackgroundColor(darkMode?0xFF1A241E:0xFFFFFFFF);
        nav.setElevation(0);
        nav.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
        nav.setItemIconTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{green,muted}));
        nav.setItemTextColor(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{green,muted}));
        nav.setItemActiveIndicatorColor(ColorStateList.valueOf(paleGreen));
        nav.getMenu().add(0,1,0,"Home").setIcon(R.drawable.ic_home);
        nav.getMenu().add(0,2,1,"Daily").setIcon(R.drawable.ic_schedule);
        nav.getMenu().add(0,3,2,"Spending").setIcon(R.drawable.ic_chart);
        nav.getMenu().add(0,4,3,"Tags").setIcon(R.drawable.ic_tag);
        nav.setSelectedItemId(currentScreen.equals("home")?1:currentScreen.equals("daily")?2:currentScreen.equals("spending")?3:4);
        nav.setOnItemSelectedListener(item->{switch(item.getItemId()){case 1:showMain();return true;case 2:showDaily();return true;case 3:showSpending();return true;case 4:showTags();return true;}return false;});
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(8);root.addView(nav,np);
    }
    private void showMain(){
        currentScreen="home";
        root=column();
        root.setBackgroundColor(bg);
        safeInsets(root,20,12,8);

        // Compact app bar: familiar Google-style typography and quiet actions.
        LinearLayout top=row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        FirebaseAuth auth=FirebaseAuth.getInstance();
        LinearLayout identity=column();
        TextView brand=text("Batwa",23,ink);
        brand.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        brand.setLetterSpacing(-0.035f);
        identity.addView(brand);
        TextView tagline=text("YOUR MONEY, IN BALANCE",9,muted);
        tagline.setLetterSpacing(0.09f);
        tagline.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams tagParams=new LinearLayout.LayoutParams(-1,-2);
        tagParams.topMargin=dp(3);
        identity.addView(tagline,tagParams);
        top.addView(identity,new LinearLayout.LayoutParams(0,-2,1));

        Button account=button(auth.getCurrentUser()==null?"Sign in":"Account");
        account.setTextSize(11);
        account.setMinHeight(dp(42));account.setMinimumHeight(dp(42));
        account.setContentDescription("Account and cloud sync");
        top.addView(account);
        account.setOnClickListener(v->{animatePress(v);showAccountDialog();});
        View gap=new View(this);top.addView(gap,new LinearLayout.LayoutParams(dp(5),1));
        Button theme=button(darkMode?"☀":"☾");
        theme.setTextSize(18);theme.setMinWidth(dp(44));theme.setMinimumWidth(dp(44));
        theme.setMinHeight(dp(44));theme.setMinimumHeight(dp(44));
        theme.setContentDescription("Toggle dark mode");
        top.addView(theme);
        theme.setOnClickListener(v->toggleDarkMode());
        View addGap=new View(this);top.addView(addGap,new LinearLayout.LayoutParams(dp(5),1));
        MaterialButton add=button("+ Add");
        add.setTextSize(12);add.setMinHeight(dp(44));add.setMinimumHeight(dp(44));
        add.setBackgroundTintList(ColorStateList.valueOf(green));
        add.setTextColor(0xFFFFFFFF);add.setStrokeWidth(0);
        top.addView(add);
        add.setOnClickListener(v->{animatePress(v);showExpenseDialog();});
        root.addView(top,new LinearLayout.LayoutParams(-1,-2));

        TextView greeting=text(greeting(),20,ink);
        greeting.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams greetingParams=new LinearLayout.LayoutParams(-1,-2);
        greetingParams.topMargin=dp(20);
        root.addView(greeting,greetingParams);
        TextView intro=text("Here’s your financial snapshot.",13,muted);
        LinearLayout.LayoutParams introParams=new LinearLayout.LayoutParams(-1,-2);
        introParams.topMargin=dp(4);
        root.addView(intro,introParams);

        syncStatusView=text("",11,muted);
        syncStatusView.setPadding(dp(10),dp(7),dp(10),dp(7));
        syncStatusView.setBackground(roundedBackground(darkMode?0xFF26362D:0xFFE8F1E9,24));
        LinearLayout.LayoutParams syncParams=new LinearLayout.LayoutParams(-2,-2);
        syncParams.topMargin=dp(12);
        root.addView(syncStatusView,syncParams);
        refreshSyncStatus();
        syncIfSignedIn();

        // The balance is the visual anchor of the home screen.
        MaterialCardView balanceCard=new MaterialCardView(this);
        balanceCard.setRadius(dp(26));
        balanceCard.setCardElevation(0);
        balanceCard.setStrokeWidth(0);
        balanceCard.setCardBackgroundColor(darkMode?0xFF214A34:0xFF185438);
        LinearLayout balanceBox=column();
        pad(balanceBox,20,19,20,17);
        TextView balanceLabel=text("AVAILABLE BALANCE",10,0xFFD5E8DA);
        balanceLabel.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        balanceLabel.setLetterSpacing(0.11f);
        balanceBox.addView(balanceLabel);
        TextView balance=text(Store.money(0),30,Color.WHITE);
        balance.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        balance.setLetterSpacing(-0.025f);
        balance.setSingleLine(true);
        balance.setTextSize(29);
        LinearLayout.LayoutParams balanceParams=new LinearLayout.LayoutParams(-1,-2);
        balanceParams.topMargin=dp(11);
        balanceBox.addView(balance,balanceParams);
        animateMoneyCount(balance,Store.balance(this));
        View separator=new View(this);
        separator.setBackgroundColor(0x44FFFFFF);
        LinearLayout.LayoutParams separatorParams=new LinearLayout.LayoutParams(-1,dp(1));
        separatorParams.topMargin=dp(16);separatorParams.bottomMargin=dp(11);
        balanceBox.addView(separator,separatorParams);
        LinearLayout balanceFooter=row();
        TextView editHint=text("Opening balance · Tap to edit",12,0xFFE0EEE4);
        balanceFooter.addView(editHint,new LinearLayout.LayoutParams(0,-2,1));
        TextView edit=text("EDIT  ›",10,0xFFFFFFFF);
        edit.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        edit.setLetterSpacing(0.06f);
        balanceFooter.addView(edit);
        balanceBox.addView(balanceFooter);
        balanceCard.addView(balanceBox);
        LinearLayout.LayoutParams balanceCardParams=new LinearLayout.LayoutParams(-1,-2);
        balanceCardParams.topMargin=dp(15);
        balanceCardParams.bottomMargin=dp(12);
        root.addView(balanceCard,balanceCardParams);
        balanceCard.setClickable(true);balanceCard.setFocusable(true);
        balanceCard.setOnClickListener(v->{animatePress(v);showOpeningBalanceDialog();});

        // Current-month cash flow at a glance.
        JSONArray transactions=Store.transactions(this);
        double[] totals=currentMonthTotals(transactions);
        LinearLayout metrics=row();
        MaterialCardView incomeCard=metricCard("INCOME",totals[0],"This month",true);
        MaterialCardView spentCard=metricCard("SPENT",totals[1],"This month",false);
        LinearLayout.LayoutParams metricParams=new LinearLayout.LayoutParams(0,-2,1);
        metricParams.rightMargin=dp(6);
        metrics.addView(incomeCard,metricParams);
        LinearLayout.LayoutParams spentParams=new LinearLayout.LayoutParams(0,-2,1);
        spentParams.leftMargin=dp(6);
        metrics.addView(spentCard,spentParams);
        root.addView(metrics);

        LinearLayout txHeading=row();
        TextView txTitle=text(homeSearchQuery.isEmpty()?"Recent activity":"Search results",19,ink);
        txTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        txHeading.addView(txTitle,new LinearLayout.LayoutParams(0,-2,1));
        Button search=button("⌕");
        search.setTextSize(22);search.setMinWidth(dp(44));search.setMinimumWidth(dp(44));
        search.setMinHeight(dp(42));search.setMinimumHeight(dp(42));
        search.setContentDescription("Search transactions");
        txHeading.addView(search);
        search.setOnClickListener(v->{animatePress(v);showTransactionSearch();});
        if(!homeSearchQuery.isEmpty()){
            Button clear=button("Clear");
            clear.setTextSize(11);clear.setMinHeight(dp(42));clear.setMinimumHeight(dp(42));
            clear.setOnClickListener(v->{homeSearchQuery="";showMain();});
            LinearLayout.LayoutParams clearParams=new LinearLayout.LayoutParams(-2,-2);
            clearParams.leftMargin=dp(5);
            txHeading.addView(clear,clearParams);
        }
        LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(-1,-2);
        headingParams.topMargin=dp(17);
        headingParams.bottomMargin=dp(3);
        root.addView(txHeading,headingParams);

        RecyclerView transactionList=new RecyclerView(this);
        transactionList.setLayoutManager(new LinearLayoutManager(this));
        transactionList.setItemViewCacheSize(12);
        transactionList.setClipToPadding(false);
        transactionList.setPadding(0,dp(2),0,dp(4));
        androidx.recyclerview.widget.DefaultItemAnimator itemAnimator=new androidx.recyclerview.widget.DefaultItemAnimator();
        itemAnimator.setAddDuration(170);itemAnimator.setRemoveDuration(140);
        itemAnimator.setMoveDuration(160);itemAnimator.setChangeDuration(130);
        transactionList.setItemAnimator(itemAnimator);
        LinearLayout.LayoutParams listParams=new LinearLayout.LayoutParams(-1,0,1);
        root.addView(transactionList,listParams);
        TransactionListAdapter transactionAdapter=new TransactionListAdapter(transactions,homeSearchQuery);
        transactionList.setAdapter(transactionAdapter);
        transactionList.addOnScrollListener(new RecyclerView.OnScrollListener(){
            @Override public void onScrolled(RecyclerView view,int dx,int dy){
                if(dy>0&&!view.canScrollVertically(1))transactionAdapter.loadOlder();
            }
        });
        transactionList.post(()->{if(!transactionList.canScrollVertically(1))transactionAdapter.loadOlder();});
        addNav();
        setContentView(root);
        animatePage(root);
    }
    private void showOpeningBalanceDialog(){
        LinearLayout box=column();pad(box,20,4,20,0);EditText amount=field("Starting balance in PKR",true);amount.setText(String.valueOf(Store.openingBalance(this)));box.addView(amount);
        new MaterialAlertDialogBuilder(this).setTitle("Edit starting balance").setMessage("Changing this amount adjusts your current balance by the difference. Your expenses and daily credits remain unchanged.").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{Double n=number(amount.getText().toString());if(n==null||n<0){Toast.makeText(this,"Enter a valid amount",Toast.LENGTH_SHORT).show();return;}Store.changeOpeningBalance(this,n);showMain();}).show();
    }
    private String[] recentFirstTagNames(JSONArray tags){
        java.util.ArrayList<String> ordered=new java.util.ArrayList<>();
        for(String recent:Store.recentTags(this)){
            for(int i=0;i<tags.length();i++){
                JSONObject item=tags.optJSONObject(i);
                if(item!=null&&item.optString("name","").equalsIgnoreCase(recent)){
                    if(!ordered.contains(item.optString("name")))ordered.add(item.optString("name"));
                    break;
                }
            }
        }
        for(int i=0;i<tags.length();i++){
            JSONObject item=tags.optJSONObject(i);if(item==null)continue;
            String name=item.optString("name","");
            boolean found=false;for(String existing:ordered)if(existing.equalsIgnoreCase(name)){found=true;break;}
            if(!found&&!name.isEmpty())ordered.add(name);
        }
        return ordered.toArray(new String[0]);
    }

    private ArrayAdapter<String> createTagAdapter(String[] names){
        return new ArrayAdapter<String>(this,android.R.layout.simple_dropdown_item_1line,names){
            private View tagRow(int position){
                String name=getItem(position);
                LinearLayout row=new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12),dp(6),dp(12),dp(6));row.setMinimumHeight(dp(46));
                TagIconView icon=new TagIconView(MainActivity.this,name,Store.tagIcon(MainActivity.this,name));
                row.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(34)));
                TextView label=text(name,14,ink);
                LinearLayout.LayoutParams labelParams=new LinearLayout.LayoutParams(-1,-2);
                labelParams.leftMargin=dp(10);row.addView(label,labelParams);
                return row;
            }
            @Override public View getView(int position,View convertView,android.view.ViewGroup parent){return tagRow(position);}
            @Override public View getDropDownView(int position,View convertView,android.view.ViewGroup parent){return tagRow(position);}
        };
    }

    private void showExpenseDialog(){
        LinearLayout box=column();pad(box,20,2,20,0);EditText amount=field("Amount (PKR)",true);EditText desc=field("Description",false);AutoCompleteTextView tag=new AutoCompleteTextView(this);tag.setSingleLine(true);tag.setHint("Search or choose tag (optional)");tag.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);tag.setThreshold(0);tag.setOnClickListener(v->tag.showDropDown());tag.setOnFocusChangeListener((v,hasFocus)->{if(hasFocus)tag.post(tag::showDropDown);});
        JSONArray tags=Store.tags(this);String[] names=recentFirstTagNames(tags);tag.setAdapter(createTagAdapter(names));tag.setDropDownHeight(dp(240));
        CheckBox debit=new CheckBox(this);debit.setText("Debit (subtract from balance)");debit.setTextColor(ink);debit.setTextSize(14);debit.setButtonTintList(ColorStateList.valueOf(green));debit.setChecked(true);
        box.addView(amount);box.addView(desc);box.addView(tag);LinearLayout.LayoutParams debitParams=new LinearLayout.LayoutParams(-1,-2);debitParams.topMargin=dp(8);box.addView(debit,debitParams);
        new MaterialAlertDialogBuilder(this).setTitle("Add transaction").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Add",(d,w)->{Double n=number(amount.getText().toString());String label=desc.getText().toString().trim(),tagName=tag.getText().toString().trim();if(n==null||n<=0||label.isEmpty()){Toast.makeText(this,"Enter an amount and description",Toast.LENGTH_SHORT).show();return;}if(!tagName.isEmpty()&&!Store.hasTag(this,tagName))Store.saveTag(this,tagName,"\\uD83C\\uDFF7\\uFE0F");double signedAmount=debit.isChecked()?-n:n;Store.addTransaction(this,label,signedAmount,System.currentTimeMillis(),tagName);showMain();}).show();
    }


    private boolean isNetworkAvailable(){
        try{
            android.net.NetworkInfo info=connectivityManager==null?null:connectivityManager.getActiveNetworkInfo();
            return info!=null&&info.isConnected();
        }catch(Exception ignored){return false;}
    }

    private void refreshSyncStatus(){
        if(syncStatusView==null)return;
        FirebaseAuth auth=FirebaseAuth.getInstance();
        if(auth.getCurrentUser()==null){
            syncStatusView.setText("Local only · sign in to sync");syncStatusView.setTextColor(muted);return;
        }
        if(!isNetworkAvailable()){
            syncStatusView.setText("●  Offline · changes saved locally");syncStatusView.setTextColor(muted);return;
        }
        if(SyncManager.isSyncing()){
            syncStatusView.setText("●  Syncing…");syncStatusView.setTextColor(green);return;
        }
        if(syncFailed){
            syncStatusView.setText("●  Sync paused · changes saved locally");syncStatusView.setTextColor(muted);return;
        }
        long last=Store.lastSyncSuccessAt(this,auth.getCurrentUser().getUid());
        if(last<=0)syncStatusView.setText("●  Ready to sync");
        else{
            long age=Math.max(0,System.currentTimeMillis()-last);
            String when=age<60_000?"Just now":new SimpleDateFormat("h:mm a",Locale.US).format(new Date(last));
            syncStatusView.setText("●  Synced · "+when);
        }
        syncStatusView.setTextColor(green);
    }

    private void syncIfSignedIn(){
        if(FirebaseAuth.getInstance().getCurrentUser()==null||!isNetworkAvailable()){
            refreshSyncStatus();return;
        }
        syncFailed=false;refreshSyncStatus();
        SyncManager.sync(this)
                .addOnSuccessListener(ignored->{syncFailed=false;refreshSyncStatus();})
                .addOnFailureListener(error->{
                    syncFailed=true;refreshSyncStatus();
                    Toast.makeText(this,"Sync paused: "+error.getMessage(),Toast.LENGTH_LONG).show();
                });
    }

    private void showAccountDialog(){
        if(FirebaseAuth.getInstance().getCurrentUser()==null){
            startActivityForResult(googleSignInClient.getSignInIntent(),RC_GOOGLE_SIGN_IN);
            return;
        }
        String email=FirebaseAuth.getInstance().getCurrentUser().getEmail();
        new MaterialAlertDialogBuilder(this).setTitle("Batwa cloud sync")
                .setMessage("Signed in as "+(email==null?"your Google account":email)+".\nYour transactions and tags sync through your private Firestore account.")
                .setPositiveButton("Sync now",(d,w)->SyncManager.sync(this)
                        .addOnSuccessListener(v->Toast.makeText(this,"Batwa is up to date",Toast.LENGTH_SHORT).show())
                        .addOnFailureListener(e->Toast.makeText(this,"Sync failed: "+e.getMessage(),Toast.LENGTH_LONG).show()))
                .setNeutralButton("Sign out",(d,w)->{
                    FirebaseAuth.getInstance().signOut();
                    googleSignInClient.signOut();
                    Toast.makeText(this,"Signed out. Local data remains on this device.",Toast.LENGTH_LONG).show();
                    showMain();
                }).setNegativeButton("Close",null).show();
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=RC_GOOGLE_SIGN_IN)return;
        try{
            GoogleSignInAccount account=GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class);
            if(account==null||account.getIdToken()==null)throw new IllegalStateException("Google did not return an ID token. Check the Firebase web OAuth client configuration.");
            com.google.firebase.auth.AuthCredential credential=GoogleAuthProvider.getCredential(account.getIdToken(),null);
            FirebaseAuth.getInstance().signInWithCredential(credential)
                    .addOnSuccessListener(result->SyncManager.sync(this)
                            .addOnSuccessListener(v->{Toast.makeText(this,"Google account connected and Batwa synced",Toast.LENGTH_LONG).show();showMain();})
                            .addOnFailureListener(e->Toast.makeText(this,"Signed in, but sync failed: "+e.getMessage(),Toast.LENGTH_LONG).show()))
                    .addOnFailureListener(e->Toast.makeText(this,"Sign-in failed: "+e.getMessage(),Toast.LENGTH_LONG).show());
        }catch(ApiException e){
            Toast.makeText(this,"Google sign-in cancelled or failed: "+e.getStatusCode(),Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,"Google sign-in failed: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }


    /** RecyclerView-backed transaction history: current month first, then older batches of 50. */
    private final class TransactionListAdapter extends RecyclerView.Adapter<TransactionListAdapter.Holder>{
        private final JSONArray source;
        private final String query;
        private final java.util.List<Integer> visible=new java.util.ArrayList<>();
        private int olderCursor;
        private boolean hasMore;
        private final long monthStart;
        TransactionListAdapter(JSONArray source,String query){
            this.source=source;this.query=query==null?"":query.trim().toLowerCase(Locale.ROOT);
            Calendar month=Calendar.getInstance();month.set(Calendar.DAY_OF_MONTH,1);startDay(month);monthStart=month.getTimeInMillis();
            olderCursor=source.length();hasMore=false;
            for(int i=0;i<source.length();i++){
                JSONObject item=source.optJSONObject(i);if(item==null)continue;
                if(item.optLong("time",0)<monthStart){olderCursor=i;hasMore=true;break;}
                if(matches(item))visible.add(i);
            }
            if(visible.isEmpty()&&hasMore)loadOlder();
        }
        private boolean matches(JSONObject item){
            return query.isEmpty()||item.optString("description","").toLowerCase(Locale.ROOT).contains(query)
                    ||item.optString("tag","").toLowerCase(Locale.ROOT).contains(query);
        }
        void loadOlder(){
            if(!hasMore)return;
            int added=0;
            while(olderCursor<source.length()&&added<50){
                int index=olderCursor++;JSONObject item=source.optJSONObject(index);
                if(item!=null&&matches(item)){visible.add(index);added++;}
            }
            hasMore=olderCursor<source.length();
            if(added>0)notifyItemRangeInserted(visible.size()-added,added);
        }
        @Override public int getItemViewType(int position){return visible.isEmpty()?1:0;}
        @Override public Holder onCreateViewHolder(android.view.ViewGroup parent,int type){
            if(type==1){TextView empty=text(source.length()==0?"No transactions yet":"No matching transactions",14,muted);pad(empty,0,24,0,24);return new Holder(empty,null,null,null,null,null);}
            LinearLayout container=column();LinearLayout item=row();pad(item,0,11,0,11);
            TagIconView icon=new TagIconView(MainActivity.this,"","↗");
            LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(42),dp(42));
            iconParams.rightMargin=dp(12);item.addView(icon,iconParams);
            LinearLayout details=column();TextView description=text("",14,ink);description.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));details.addView(description);
            TextView meta=text("",11,muted);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-2,-2);mp.topMargin=dp(5);details.addView(meta,mp);
            item.addView(details,new LinearLayout.LayoutParams(0,-2,1));
            TextView amount=text("",13,green);amount.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));amount.setGravity(Gravity.CENTER_VERTICAL);item.addView(amount);
            container.addView(item);View divider=new View(MainActivity.this);divider.setBackgroundColor(line);container.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
            return new Holder(container,item,icon,description,meta,amount);
        }
        @Override public void onBindViewHolder(Holder h,int position){
            if(visible.isEmpty())return;
            int index=visible.get(position);JSONObject item=source.optJSONObject(index);if(item==null)return;
            String desc=item.optString("description","Transaction"),tag=item.optString("tag","");
            double amount=item.optDouble("amount",0);long time=item.optLong("time",0);
            h.icon.setTagIcon(tag,tag.isEmpty()?"↗":Store.tagIcon(MainActivity.this,tag));
            h.description.setText(desc);
            h.meta.setText((tag.isEmpty()?"":tag+"  ·  ")+Store.date(time));
            h.amount.setText((amount>=0?"+ ":"− ")+Store.money(Math.abs(amount)));h.amount.setTextColor(amount>=0?green:red);
            h.item.setForeground(getDrawable(android.R.drawable.list_selector_background));
            if(!h.hasAnimated){h.hasAnimated=true;h.item.setAlpha(0f);h.item.setTranslationY(dp(5));h.item.animate().alpha(1f).translationY(0f).setDuration(170).setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();}
            h.item.setOnClickListener(v->{if("Starting balance".equalsIgnoreCase(item.optString("description","")))showOpeningBalanceDialog();else showTransactionEditor(index,item);});
        }
        @Override public int getItemCount(){return visible.isEmpty()?1:visible.size();}
        final class Holder extends RecyclerView.ViewHolder{
            final LinearLayout item;final TagIconView icon;final TextView description,meta,amount;boolean hasAnimated;
            Holder(View container,LinearLayout item,TagIconView icon,TextView description,TextView meta,TextView amount){super(container);this.item=item;this.icon=icon;this.description=description;this.meta=meta;this.amount=amount;}
        }
    }

    private int countMatchingTransactions(JSONArray arr,String query){
        int count=0;String q=query.toLowerCase(Locale.ROOT);
        for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;
            if(o.optString("description","").toLowerCase(Locale.ROOT).contains(q)||o.optString("tag","").toLowerCase(Locale.ROOT).contains(q))count++;
        }
        return count;
    }
    private void showTransactionSearch(){
        EditText query=field("Search descriptions or tags",false);
        query.setText(homeSearchQuery);
        LinearLayout box=column();pad(box,20,4,20,0);box.addView(query);
        new MaterialAlertDialogBuilder(this).setTitle("Search transactions").setView(box)
            .setNegativeButton("Cancel",null)
            .setNeutralButton("Clear",(d,w)->{homeSearchQuery="";showMain();})
            .setPositiveButton("Search",(d,w)->{homeSearchQuery=query.getText().toString().trim();showMain();})
            .show();
    }

    private void showDaily(){
        pageBase("daily","Daily income");
        ScrollView content=new ScrollView(this);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,0,1);root.addView(content,cp);
        LinearLayout form=column();pad(form,0,4,0,8);content.addView(form);
        TextView hint=text("Automatically add this amount to your balance every day.",14,muted);form.addView(hint);
        EditText amount=field("Amount in PKR",true);amount.setText(Store.dailyEnabled(this)?String.valueOf(Store.dailyAmount(this)):"");LinearLayout.LayoutParams am=new LinearLayout.LayoutParams(-1,-2);am.topMargin=dp(24);form.addView(amount,am);
        selectedHour=Store.dailyHour(this);selectedMinute=Store.dailyMinute(this);Button time=button("Time: "+String.format(Locale.US,"%02d:%02d",selectedHour,selectedMinute));LinearLayout.LayoutParams tm=new LinearLayout.LayoutParams(-1,-2);tm.topMargin=dp(14);form.addView(time,tm);
        time.setOnClickListener(v->new TimePickerDialog(this,(view,h,m)->{selectedHour=h;selectedMinute=m;time.setText("Time: "+String.format(Locale.US,"%02d:%02d",h,m));},selectedHour,selectedMinute,true).show());
        Button save=button("Save daily income");LinearLayout.LayoutParams sm=new LinearLayout.LayoutParams(-1,-2);sm.topMargin=dp(18);form.addView(save,sm);
        TextView note=text("Daily credits are recorded as transactions. If Android delays an alarm, Batwa catches up when you next open the app.",12,muted);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(16);form.addView(note,np);
        save.setOnClickListener(v->{Double n=number(amount.getText().toString());if(n==null||n<=0){amount.setError("Enter a positive amount");return;}Store.saveDaily(this,n,selectedHour,selectedMinute);if(Build.VERSION.SDK_INT>=31&&!getSystemService(android.app.AlarmManager.class).canScheduleExactAlarms()){Intent intent=new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()));startActivity(intent);Toast.makeText(this,"Allow alarms, then return to Batwa",Toast.LENGTH_LONG).show();}else Alarm.schedule(this);Toast.makeText(this,"Daily income saved",Toast.LENGTH_SHORT).show();showDaily();});
        addNav();setContentView(root);animatePage(root);
    }
    private void showSpending(){
        pageBase("spending","Spending by tag");
        TextView range=text("DATE RANGE",10,muted);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(12);root.addView(range,rp);
        LinearLayout dates=row();
        Button from=button("From: "+shortDate(rangeStart)),to=button("To: "+shortDate(rangeEnd));
        LinearLayout.LayoutParams fromParams=new LinearLayout.LayoutParams(0,-2,1);fromParams.rightMargin=dp(6);
        LinearLayout.LayoutParams toParams=new LinearLayout.LayoutParams(0,-2,1);toParams.leftMargin=dp(6);
        dates.addView(from,fromParams);dates.addView(to,toParams);root.addView(dates);
        from.setOnClickListener(v->pickDate(true,from,to));to.setOnClickListener(v->pickDate(false,from,to));

        // Compact, four-option preset strip: month shortcuts first, then relative days.
        LinearLayout quickRanges=row();
        quickRanges.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams quickParams=new LinearLayout.LayoutParams(-1,-2);
        quickParams.topMargin=dp(10);
        Calendar current=Calendar.getInstance();
        Calendar previous=(Calendar)current.clone();previous.add(Calendar.MONTH,-1);
        String previousMonth=new SimpleDateFormat("MMM",Locale.US).format(previous.getTime()).toUpperCase(Locale.US);
        String currentMonth=new SimpleDateFormat("MMM",Locale.US).format(current.getTime()).toUpperCase(Locale.US);
        MaterialButton[] presets=new MaterialButton[]{
                button(previousMonth+"\nLast month"),
                button(currentMonth+"\nThis month"),
                button("Yesterday"),
                button("Today")
        };
        for(int i=0;i<presets.length;i++){
            final int preset=i;
            MaterialButton chip=presets[i];
            chip.setTextSize(11);
            chip.setMinHeight(dp(46));chip.setMinimumHeight(dp(46));
            chip.setInsetTop(0);chip.setInsetBottom(0);
            chip.setPadding(dp(2),dp(3),dp(2),dp(3));
            chip.setCornerRadius(dp(12));
            chip.setStrokeWidth(dp(1));
            chip.setStrokeColor(ColorStateList.valueOf(selectedSpendingPreset==i?green:line));
            chip.setBackgroundTintList(ColorStateList.valueOf(selectedSpendingPreset==i?green:(darkMode?0xFF1A241E:0xFFFFFFFF)));
            chip.setTextColor(selectedSpendingPreset==i?0xFFFFFFFF:ink);
            LinearLayout.LayoutParams chipParams=new LinearLayout.LayoutParams(0,dp(48),1);
            if(i>0)chipParams.leftMargin=dp(5);
            if(i<presets.length-1)chipParams.rightMargin=dp(1);
            quickRanges.addView(chip,chipParams);
            chip.setOnClickListener(v->selectSpendingRange(preset));
        }
        root.addView(quickRanges,quickParams);

        ScrollView scroll=new ScrollView(this);
        LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,0,1);scp.topMargin=dp(12);root.addView(scroll,scp);
        LinearLayout list=column();scroll.addView(list);
        java.util.LinkedHashMap<String,Double> totals=new java.util.LinkedHashMap<>();
        JSONArray tx=Store.transactions(this);double grandTotal=0;
        for(int i=0;i<tx.length();i++)try{
            JSONObject o=tx.getJSONObject(i);double amount=o.optDouble("amount",0);long time=o.optLong("time",0);
            if(amount>=0||time<rangeStart||time>rangeEnd)continue;
            String tag=o.optString("tag","").trim();if(tag.isEmpty())tag="Untagged";
            double expense=Math.abs(amount);grandTotal+=expense;
            totals.put(tag,totals.containsKey(tag)?totals.get(tag)+expense:expense);
        }catch(Exception ignored){}

        MaterialCardView totalCard=card();totalCard.setCardBackgroundColor(paleGreen);
        LinearLayout totalContent=column();pad(totalContent,16,12,16,12);
        TextView totalLabel=text("TOTAL EXPENSES",11,muted);
        TextView totalValue=text(Store.money(0),22,green);totalValue.setTypeface(null,1);
        totalContent.addView(totalLabel);totalContent.addView(totalValue);animateMoneyCount(totalValue,grandTotal);totalCard.addView(totalContent);
        LinearLayout.LayoutParams totalParams=new LinearLayout.LayoutParams(-1,-2);totalParams.bottomMargin=dp(12);list.addView(totalCard,totalParams);

        java.util.List<java.util.Map.Entry<String,Double>> sorted=new java.util.ArrayList<>(totals.entrySet());
        sorted.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
        if(sorted.isEmpty()){
            TextView empty=text("No expenses in this date range",14,muted);pad(empty,0,24,0,24);list.addView(empty);
        }else for(java.util.Map.Entry<String,Double> entry:sorted){
            String name=entry.getKey();LinearLayout item=row();pad(item,0,14,0,14);
            TagIconView icon=new TagIconView(this,name,name.equals("Untagged")?"▫️":Store.tagIcon(this,name));LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(46),dp(46));item.addView(icon,iconLp);
            TextView title=text(name,16,ink);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1);tlp.leftMargin=dp(12);item.addView(title,tlp);
            TextView value=text(Store.money(entry.getValue()),14,red);value.setTypeface(null,1);item.addView(value);
            item.setClickable(true);item.setFocusable(true);item.setForeground(getDrawable(android.R.drawable.list_selector_background));
            item.setOnClickListener(v->showTagTransactions(name));
            list.addView(item);
            View divider=new View(this);divider.setBackgroundColor(line);list.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        addNav();setContentView(root);animatePage(root);
    }

    private void showTagTransactions(String tagName){
        LinearLayout content=column();pad(content,20,4,20,4);
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        JSONArray transactions=Store.transactions(this);double total=0;int count=0;
        for(int i=0;i<transactions.length();i++){
            JSONObject transaction=transactions.optJSONObject(i);if(transaction==null)continue;
            double amount=transaction.optDouble("amount",0);long time=transaction.optLong("time",0);
            String tag=transaction.optString("tag","").trim();if(tag.isEmpty())tag="Untagged";
            if(amount>=0||time<rangeStart||time>rangeEnd||!tag.equalsIgnoreCase(tagName))continue;
            total+=Math.abs(amount);count++;
            LinearLayout row=column();pad(row,0,10,0,10);
            TextView description=text(transaction.optString("description","(No description)"),15,ink);description.setTypeface(null,1);
            TextView amountText=text(Store.money(Math.abs(amount)),14,red);amountText.setTypeface(null,1);
            TextView dateText=text(Store.date(time),12,muted);
            row.addView(description);row.addView(amountText);row.addView(dateText);content.addView(row);
            View divider=new View(this);divider.setBackgroundColor(line);content.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        if(count==0){TextView empty=text("No transactions for this tag in the selected date range.",14,muted);pad(empty,0,16,0,16);content.addView(empty);}
        new MaterialAlertDialogBuilder(this).setTitle(tagName+" · "+count+" transactions")
                .setMessage("Date range: "+shortDate(rangeStart)+" – "+shortDate(rangeEnd)+"\nTotal: "+Store.money(total))
                .setView(scroll).setPositiveButton("Close",null).show();
    }

    private void selectSpendingRange(int range){
        Calendar start=Calendar.getInstance();
        Calendar end=Calendar.getInstance();
        if(range==0){ // Previous calendar month
            start.set(Calendar.DAY_OF_MONTH,1);
            start.add(Calendar.MONTH,-1);
            end.setTimeInMillis(start.getTimeInMillis());
            end.set(Calendar.DAY_OF_MONTH,end.getActualMaximum(Calendar.DAY_OF_MONTH));
        }else if(range==1){ // Current calendar month through today
            start.set(Calendar.DAY_OF_MONTH,1);
        }else if(range==2){ // Yesterday
            start.add(Calendar.DAY_OF_MONTH,-1);
            end.setTimeInMillis(start.getTimeInMillis());
        }else{ // Today
            start.setTimeInMillis(System.currentTimeMillis());
            end.setTimeInMillis(start.getTimeInMillis());
        }
        startDay(start);endDay(end);
        rangeStart=start.getTimeInMillis();
        rangeEnd=end.getTimeInMillis();
        selectedSpendingPreset=range;
        showSpending();
    }

    private void pickDate(boolean isStart,Button from,Button to){
        Calendar c=Calendar.getInstance();c.setTimeInMillis(isStart?rangeStart:rangeEnd);
        new DatePickerDialog(this,(view,y,m,d)->{
            Calendar chosen=Calendar.getInstance();chosen.set(y,m,d);if(isStart)startDay(chosen);else endDay(chosen);
            long value=chosen.getTimeInMillis();
            if(isStart){if(value>rangeEnd){Toast.makeText(this,"Start date must be on or before end date",Toast.LENGTH_SHORT).show();return;}rangeStart=value;from.setText("From: "+shortDate(value));}
            else{if(value<rangeStart){Toast.makeText(this,"End date must be on or after start date",Toast.LENGTH_SHORT).show();return;}rangeEnd=value;to.setText("To: "+shortDate(value));}
            selectedSpendingPreset=-1;
            showSpending();
        },c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void showTags(){
        pageBase("tags","Manage tags");syncIfSignedIn();
        Button add=button("+ Add tag");LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(12);
        root.addView(add,ap);add.setOnClickListener(v->showTagEditor(null,null));
        ScrollView scroll=new ScrollView(this);LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,0,1);scp.topMargin=dp(8);
        root.addView(scroll,scp);LinearLayout list=column();scroll.addView(list);JSONArray arr=Store.tags(this);
        if(arr.length()==0){TextView empty=text("No tags yet. Add a tag here or type one when adding an expense.",14,muted);pad(empty,0,20,0,20);list.addView(empty);}
        for(int i=0;i<arr.length();i++){
            JSONObject o=arr.optJSONObject(i);if(o==null)continue;
            String name=o.optString("name"),icon=o.optString("icon","🏷️");
            LinearLayout item=row();pad(item,0,10,0,10);TagIconView ico=new TagIconView(this,name,icon);LinearLayout.LayoutParams icoLp=new LinearLayout.LayoutParams(dp(46),dp(46));item.addView(ico,icoLp);
            TextView nm=text(name,16,ink);nm.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            LinearLayout.LayoutParams nmp=new LinearLayout.LayoutParams(0,-2,1);nmp.leftMargin=dp(12);item.addView(nm,nmp);

            Button edit=button("Edit");
            edit.setTextSize(12);
            edit.setSingleLine(true);edit.setMaxLines(1);
            edit.setMinWidth(0);edit.setMinimumWidth(0);edit.setPadding(dp(2),0,dp(2),0);
            edit.setContentDescription("Edit "+name);
            LinearLayout.LayoutParams editParams=new LinearLayout.LayoutParams(dp(48),dp(48));
            editParams.leftMargin=dp(4);item.addView(edit,editParams);

            Button del=button("Delete");
            del.setTextSize(12);
            del.setSingleLine(true);del.setMaxLines(1);
            del.setMinWidth(0);del.setMinimumWidth(0);del.setPadding(dp(2),0,dp(2),0);
            del.setTextColor(red);
            del.setContentDescription("Delete "+name);
            LinearLayout.LayoutParams deleteParams=new LinearLayout.LayoutParams(dp(58),dp(48));
            deleteParams.leftMargin=dp(4);item.addView(del,deleteParams);
            edit.setOnClickListener(v->showTagEditor(name,icon));
            del.setOnClickListener(v->new MaterialAlertDialogBuilder(this).setTitle("Delete tag?")
                    .setMessage("Transactions using this tag will remain, but become untagged.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{Store.deleteTag(this,name);showTags();}).show());
            list.addView(item);View divider=new View(this);divider.setBackgroundColor(line);list.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        addNav();setContentView(root);animatePage(root);
    }

    private void showTransactionEditor(int index, JSONObject transaction){
        LinearLayout box=column();pad(box,20,4,20,0);
        EditText amount=field("Signed amount: + income / - expense",true);
        amount.setText(String.valueOf(transaction.optDouble("amount",0)));
        EditText description=field("Description",false);
        description.setText(transaction.optString("description",""));
        AutoCompleteTextView tag=new AutoCompleteTextView(this);
        tag.setSingleLine(true);tag.setHint("Tag (optional)");tag.setText(transaction.optString("tag",""));
        JSONArray tags=Store.tags(this);String[] names=recentFirstTagNames(tags);
        tag.setThreshold(0);tag.setOnClickListener(v->tag.showDropDown());
        tag.setAdapter(createTagAdapter(names));tag.setDropDownHeight(dp(240));
        Calendar timestamp=Calendar.getInstance();timestamp.setTimeInMillis(transaction.optLong("time",System.currentTimeMillis()));
        Button dateTime=button("Date & time: "+Store.date(timestamp.getTimeInMillis()));
        amount.setHint("Amount (use minus for expense)");box.addView(amount);box.addView(description);box.addView(tag);box.addView(dateTime);
        dateTime.setOnClickListener(v->{
            Calendar c=(Calendar)timestamp.clone();
            new DatePickerDialog(this,(view,y,m,d)->{
                timestamp.set(Calendar.YEAR,y);timestamp.set(Calendar.MONTH,m);timestamp.set(Calendar.DAY_OF_MONTH,d);
                new TimePickerDialog(this,(tv,h,min)->{
                    timestamp.set(Calendar.HOUR_OF_DAY,h);timestamp.set(Calendar.MINUTE,min);
                    dateTime.setText("Date & time: "+Store.date(timestamp.getTimeInMillis()));
                },timestamp.get(Calendar.HOUR_OF_DAY),timestamp.get(Calendar.MINUTE),false).show();
            },timestamp.get(Calendar.YEAR),timestamp.get(Calendar.MONTH),timestamp.get(Calendar.DAY_OF_MONTH)).show();
        });
        AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("Edit transaction").setView(box)
                .setNegativeButton("Cancel",null).setNeutralButton("Delete",null).setPositiveButton("Save",null).create();
        dialog.setOnShowListener(x->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                Double n=number(amount.getText().toString());
                String desc=description.getText().toString().trim(),tagName=tag.getText().toString().trim();
                if(n==null||n==0){amount.setError("Enter a non-zero amount");return;}
                if(desc.isEmpty()){description.setError("Enter a description");return;}
                if(!tagName.isEmpty()&&!Store.hasTag(this,tagName))Store.saveTag(this,tagName,"\\uD83C\\uDFF7\\uFE0F");
                Store.updateTransaction(this,index,desc,n,timestamp.getTimeInMillis(),tagName);
                dialog.dismiss();showMain();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->
                new MaterialAlertDialogBuilder(this).setTitle("Delete transaction?")
                    .setMessage("This will remove the transaction and adjust your balance.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                        JSONObject deleted=Store.deleteTransaction(this,index);
                        dialog.dismiss();showMain();
                        if(deleted!=null){
                            Snackbar.make(root,"Transaction deleted",Snackbar.LENGTH_LONG)
                                     .setAction("UNDO",undoView->{
                                        Store.undoTransaction(this,deleted);
                                        syncFailed=false;showMain();syncIfSignedIn();
                                    }).show();
                        }
                    }).show());
        });
        dialog.show();
    }

    private void showTagEditor(String oldName,String oldIcon){
        boolean editing=oldName!=null;LinearLayout box=column();pad(box,20,4,20,0);EditText name=field("Tag name",false);if(editing)name.setText(oldName);box.addView(name);final String[] icon={editing?oldIcon:"\\uD83C\\uDFF7\\uFE0F"};Button choose=button(icon[0].startsWith("3d:")?"Choose icon · 3D":"Choose icon  "+icon[0]);box.addView(choose);choose.setOnClickListener(v->showIconPicker(icon,choose));
        AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle(editing?"Update tag":"New tag").setView(box).setNegativeButton("Cancel",null).setPositiveButton(editing?"Save":"Add",null).create();dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String n=name.getText().toString().trim();if(n.isEmpty()){name.setError("Enter a tag name");return;}if(Store.hasTag(this,n)&&(!editing||!n.equalsIgnoreCase(oldName))){name.setError("This tag already exists");return;}if(editing)Store.renameTag(this,oldName,n,icon[0]);else Store.saveTag(this,n,icon[0]);dialog.dismiss();showTags();}));dialog.show();
    }

    /** Opens a virtualized searchable icon catalogue. RecyclerView creates only visible cells. */
    private void showIconPicker(String[] selected, Button trigger) {
        LinearLayout panel=column();
        pad(panel,16,4,16,8);
        TextView threeDHeading=text("3D illustrations",12,muted);
        threeDHeading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        panel.addView(threeDHeading);
        RecyclerView threeDList=new RecyclerView(this);
        threeDList.setLayoutManager(new GridLayoutManager(this,5));
        threeDList.setHasFixedSize(true);
        LinearLayout.LayoutParams threeDParams=new LinearLayout.LayoutParams(-1,dp(188));
        threeDParams.topMargin=dp(5);threeDParams.bottomMargin=dp(10);
        panel.addView(threeDList,threeDParams);
        threeDList.setAdapter(new ThreeDIconGridAdapter());

        TextView emojiHeading=text("Emoji catalogue",12,muted);
        emojiHeading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams emojiHeadingParams=new LinearLayout.LayoutParams(-1,-2);
        emojiHeadingParams.bottomMargin=dp(5);panel.addView(emojiHeading,emojiHeadingParams);
        EditText search=field("Search icons (e.g. cigarettes, internet, cup of tea)",false);
        search.setSingleLine(true);
        panel.addView(search,new LinearLayout.LayoutParams(-1,-2));
        TextView count=text("",12,muted);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);
        cp.topMargin=dp(8);cp.bottomMargin=dp(6);panel.addView(count,cp);

        RecyclerView list=new RecyclerView(this);
        list.setLayoutManager(new GridLayoutManager(this,5));
        list.setHasFixedSize(true);
        list.setItemViewCacheSize(20);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(260));
        panel.addView(list,lp);

        activeIconSelection=selected;activeIconTrigger=trigger;
        IconGridAdapter adapter=new IconGridAdapter();
        list.setAdapter(adapter);
        Runnable refresh=()->{
            java.util.List<IconCatalog.Item> matches=IconCatalog.search(search.getText().toString());
            count.setText(matches.size()+" icons available");
            adapter.setItems(matches);
            list.scrollToPosition(0);
        };
        refresh.run();
        search.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){refresh.run();}
            @Override public void afterTextChanged(Editable e){}
        });
        AlertDialog picker=new MaterialAlertDialogBuilder(this).setTitle("Choose tag icon").setView(panel).setNegativeButton("Close",null).create();
        picker.show();
        if(picker.getWindow()!=null)picker.getWindow().setLayout(-1,-2);
        picker.setOnDismissListener(d->{activeIconSelection=null;activeIconTrigger=null;});
    }

    private static final String[] THREE_D_ICON_LABELS={
        "Money","Income","Food","Cigarettes","Subscriptions",
        "Home","Bills","Fuel","Internet","Groceries",
        "Medicine","Hospital","Luxury","Apparel","Accessories",
        "Lifestyle","Miscellaneous","Debits","Restaurant","Fleet"
    };

    private void selectedIconCallback(String iconValue){
        if(activeIconSelection!=null)activeIconSelection[0]=iconValue;
        if(activeIconTrigger!=null)activeIconTrigger.setText(iconValue.startsWith("3d:")?"Choose icon · 3D":"Choose icon  "+iconValue);
    }

    private final class ThreeDIconGridAdapter extends RecyclerView.Adapter<ThreeDIconGridAdapter.Holder>{
        @Override public Holder onCreateViewHolder(android.view.ViewGroup parent,int viewType){
            TagIconView icon=new TagIconView(MainActivity.this,"","3d:0");
            RecyclerView.LayoutParams lp=new RecyclerView.LayoutParams(-1,dp(42));
            lp.setMargins(dp(2),dp(2),dp(2),dp(2));icon.setLayoutParams(lp);
            icon.setBackground(roundedBackground(darkMode?0xFF26382D:0xFFF0F6F1,12));
            icon.setElevation(dp(1));icon.setClickable(true);icon.setFocusable(true);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            return new Holder(icon);
        }
        @Override public void onBindViewHolder(Holder holder,int position){
            holder.icon.setTagIcon("","3d:"+position);
            holder.icon.setContentDescription(THREE_D_ICON_LABELS[position]);
            holder.icon.setOnClickListener(v->selectedIconCallback("3d:"+position));
        }
        @Override public int getItemCount(){return THREE_D_ICON_LABELS.length;}
        final class Holder extends RecyclerView.ViewHolder{
            final TagIconView icon;
            Holder(TagIconView icon){super(icon);this.icon=icon;}
        }
    }

    private final class IconGridAdapter extends RecyclerView.Adapter<IconGridAdapter.Holder> {
        private java.util.List<IconCatalog.Item> items=new java.util.ArrayList<>();
        void setItems(java.util.List<IconCatalog.Item> next){items=next;notifyDataSetChanged();}
        @Override public Holder onCreateViewHolder(android.view.ViewGroup parent,int viewType){
            MaterialButton b=new MaterialButton(MainActivity.this);
            b.setTextSize(22);b.setAllCaps(false);b.setInsetTop(0);b.setInsetBottom(0);
            b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);b.setCornerRadius(dp(12));
            RecyclerView.LayoutParams lp=new RecyclerView.LayoutParams(-1,dp(52));
            lp.setMargins(dp(2),dp(2),dp(2),dp(2));b.setLayoutParams(lp);
            return new Holder(b);
        }
        @Override public void onBindViewHolder(Holder holder,int position){
            IconCatalog.Item item=items.get(position);
            holder.button.setText(item.emoji);
            holder.button.setElevation(dp(1));
            holder.button.setBackgroundTintList(ColorStateList.valueOf(darkMode?0xFF26382D:0xFFF0F6F1));
            holder.button.setStrokeColor(ColorStateList.valueOf(line));holder.button.setStrokeWidth(dp(1));
            holder.button.setContentDescription(item.keywords);
            holder.button.setOnClickListener(v->{
                // Selection is applied to the tag editor; closing the picker is optional.
                MainActivity.this.selectedIconCallback(item.emoji);
            });
        }
        @Override public int getItemCount(){return items.size();}
        final class Holder extends RecyclerView.ViewHolder {
            final MaterialButton button;
            Holder(MaterialButton b){super(b);button=b;}
        }
remove old callback    }
    private String[] activeIconSelection;
    private Button activeIconTrigger;

    @Override protected void onStart(){super.onStart();try{if(connectivityManager!=null)connectivityManager.registerDefaultNetworkCallback(networkCallback);}catch(Exception ignored){}}
    @Override protected void onStop(){try{if(connectivityManager!=null)connectivityManager.unregisterNetworkCallback(networkCallback);}catch(Exception ignored){}super.onStop();}
    @Override protected void onResume(){super.onResume();if(Store.isSetup(this)){maybeCatchUp();syncIfSignedIn();if(root!=null){if(currentScreen.equals("daily"))showDaily();else if(currentScreen.equals("spending"))showSpending();else if(currentScreen.equals("tags"))showTags();else showMain();}}}
}


