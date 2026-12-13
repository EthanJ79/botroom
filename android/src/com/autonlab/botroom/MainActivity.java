package com.autonlab.botroom;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.view.WindowInsets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private RoomClient room;
    private boolean busy,visible;
    private LinearLayout root, feed;
    private ScrollView timeline;
    private TextView status;
    private Spinner recipients;
    private EditText compose;
    private String lastMessages="";
    private final ArrayList<String> names=new ArrayList<>();
    private static final int GREEN=0xffb5ff9d, MUTED=0xffc7bfd4, WHITE=0xfff6f3fa, BG=0xff181625;
    private final Runnable timer=new Runnable(){
        @Override public void run(){
            if(visible && room!=null){ request("snapshot",new JSONObject(),false,null);ui.postDelayed(this,3000); }
        }
    };

    @SuppressWarnings("deprecation")
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().getDecorView().setOnApplyWindowInsetsListener((v,insets)->{
            if (Build.VERSION.SDK_INT >= 30){
                Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        showLogin();
    }
    @Override protected void onResume(){super.onResume();visible=true;if(room!=null)ui.post(timer);}
    @Override protected void onPause(){visible=false;ui.removeCallbacks(timer);super.onPause();}
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);io.shutdownNow();super.onDestroy();}

    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private TextView label(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(5),0,dp(5));return v;
    }
    private void base(){
        root=column();root.setPadding(dp(18),dp(10),dp(18),dp(12));root.setBackgroundColor(BG);
    }
    private void heading(String subtitle){
        TextView h=label("Botroom.",40,GREEN);h.setTypeface(Typeface.DEFAULT_BOLD);root.addView(h);root.addView(label(subtitle,15,MUTED));
    }
    private EditText field(String hint,boolean secret){
        EditText f=new EditText(this);f.setHint(hint);f.setTextColor(WHITE);f.setHintTextColor(MUTED);f.setSaveEnabled(false);
        f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        f.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        return f;
    }
    private Button button(String title){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(BG);b.setBackgroundTintList(ColorStateList.valueOf(GREEN));return b;
    }
    private void showLogin(){
        room=null;ui.removeCallbacks(timer);base();heading("Windows와 같은 Wi-Fi에서 접속");
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(root);setContentView(scroll);
        EditText url=field("https://192.168.0.10:8767",false);
        url.setSingleLine(true);
        EditText pin=field("PC에 표시된 64자리 지문",false);
        EditText key=field("owner 토큰",true);
        root.addView(label("작업실 주소",15,WHITE));root.addView(url);
        root.addView(label("PC 인증서 지문",15,WHITE));root.addView(pin);
        root.addView(label("작업실 토큰",15,WHITE));root.addView(key);
        Button connect=button("안전하게 연결");root.addView(connect);
        status=label("지문은 Windows 실행창에서 직접 확인하세요.",14,MUTED);root.addView(status);
        connect.setOnClickListener(v->{
            try {
                room=new RoomClient(url.getText().toString(),pin.getText().toString(),key.getText().toString().trim());
                connect.setEnabled(false);
                request("snapshot",new JSONObject(),true,connect);
            } catch(GeneralSecurityException | IllegalArgumentException e){
                status.setText(e.getMessage());
            }
        });
    }
    private void showRoom(JSONObject data){
        base();heading("비공개 작업실 · PC 실행");
        status=label("연결됨",14,MUTED);root.addView(status);
        timeline=new ScrollView(this);timeline.setFillViewport(true);feed=column();timeline.addView(feed);
        root.addView(timeline,new LinearLayout.LayoutParams(-1,0,1f));
        recipients=new Spinner(this);root.addView(recipients);
        compose=field("메시지 또는 맡길 일",false);
        compose.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        compose.setMaxLines(4);root.addView(compose);
        Button send=button("보내기"), exit=button("연결 종료");
        LinearLayout bar=new LinearLayout(this);
        bar.addView(exit,new LinearLayout.LayoutParams(0,-2,1f));
        bar.addView(send,new LinearLayout.LayoutParams(0,-2,2f));root.addView(bar);
        setContentView(root);
        exit.setOnClickListener(v->showLogin());
        send.setOnClickListener(v->{
            if(busy)return;
            String body=compose.getText().toString().trim();
            if(body.isEmpty() || body.length()>8000){status.setText("1~8,000자로 입력하세요.");return;}
            int index=recipients.getSelectedItemPosition();
            String to=(index>0 && index<names.size())?names.get(index):"";
            try {
                JSONObject args=new JSONObject().put("text",body);
                if(!to.isEmpty())args.put("to",to);
                request(to.isEmpty()?"say":"assign",args,false,send);
            }catch(Exception e){status.setText("메시지를 구성하지 못했어요.");}
        });
        lastMessages="";names.clear();render(data);ui.removeCallbacks(timer);if(visible)ui.postDelayed(timer,3000);
    }
    private void request(String operation,JSONObject args,boolean login,Button button){
        if(busy||room==null)return;
        busy=true;if(button!=null)button.setEnabled(false);
        RoomClient client=room;
        io.execute(()->{
            JSONObject result=null;String error=null;boolean sent=false;
            try {
                JSONObject envelope=new JSONObject().put("op",operation).put("args",args);
                result=new JSONObject(client.post(envelope.toString()));
                if(!operation.equals("snapshot")){
                    sent=true;
                    result=new JSONObject(client.post("{\"op\":\"snapshot\",\"args\":{}}"));
                }
            }catch(SSLException e){error="PC 인증서가 일치하지 않아요. 실행창의 지문을 다시 확인하세요.";}
            catch(IOException e){
                error=e.getMessage()!=null && (e.getMessage().startsWith("토큰")||e.getMessage().startsWith("작업실 요청 실패"))?
                    e.getMessage():"같은 Wi-Fi인지, Windows 연결창과 방화벽 상태를 확인하세요.";
            }catch(Exception e){error="작업실 응답을 읽지 못했어요.";}
            JSONObject state=result;String msg=error;boolean wrote=sent;
            ui.post(()->{
                busy=false;
                if(isDestroyed()||room!=client)return;
                if(button!=null)button.setEnabled(true);
                if(wrote)compose.setText("");
                if(msg!=null){status.setText(wrote?"보냈지만 새로고침하지 못했어요. "+msg:msg);if(login)room=null;return;}
                if(login)showRoom(state);
                else render(state);
            });
        });
    }
    private void render(JSONObject data){
        if(data==null)return;
        JSONArray tasks=data.optJSONArray("tasks");
        int queued=0,running=0,done=0;
        if(tasks!=null)for(int i=0;i<tasks.length();i++){
            JSONObject t=tasks.optJSONObject(i);if(t==null)continue;
            switch(t.optString("status")){case "queued":queued++;break;case "running":running++;break;case "done":done++;break;}
        }
        status.setText("연결됨  ·  대기 "+queued+"  ·  진행 "+running+"  ·  완료 "+done);
        JSONArray members=data.optJSONArray("participants");
        ArrayList<String> newer=new ArrayList<>();newer.add("");
        if(members!=null)for(int i=0;i<members.length();i++){
            String name=members.optString(i);if(!name.equals(data.optString("me")))newer.add(name);
        }
        if(!newer.equals(names)){
            Object selected=recipients.getSelectedItem();names.clear();names.addAll(newer);
            ArrayList<String> choices=new ArrayList<>();choices.add("일반 대화");
            for(int i=1;i<names.size();i++)choices.add("@"+names.get(i)+" 업무 배정");
            ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices);
            recipients.setAdapter(adapter);
            if(selected!=null && choices.contains(selected))recipients.setSelection(choices.indexOf(selected));
        }
        JSONArray messages=data.optJSONArray("messages");
        if(messages==null)return;
        String signature=messages.toString();
        if(signature.equals(lastMessages))return;
        boolean bottom=feed.getHeight()-timeline.getScrollY()-timeline.getHeight()<dp(55)||lastMessages.isEmpty();
        lastMessages=signature;feed.removeAllViews();
        if(messages.length()==0) feed.addView(label("아직 대화가 없어요. 첫 메시지를 보내세요.",15,MUTED));
        for(int i=0;i<messages.length();i++){
            JSONObject m=messages.optJSONObject(i);if(m==null)continue;
            String badge=m.optString("kind");
            if(badge.equals("result"))badge=" · 결과";
            else if(badge.equals("assignment"))badge=" · 배정";
            else if(badge.equals("claimed"))badge=" · 시작";
            else if(badge.equals("cancelled"))badge=" · 취소";
            else badge="";
            int id=m.optInt("task");
            feed.addView(label("@"+m.optString("sender")+badge+(id>0?" #"+id:""),14,GREEN));
            TextView body=label(m.optString("body"),16,WHITE);body.setTextIsSelectable(true);feed.addView(body);
            View divider=new View(this);divider.setBackgroundColor(Color.rgb(55,51,71));
            feed.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        if(bottom)timeline.post(()->timeline.fullScroll(View.FOCUS_DOWN));
    }
}
