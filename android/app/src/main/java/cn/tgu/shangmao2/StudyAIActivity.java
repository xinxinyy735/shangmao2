package cn.tgu.shangmao2;

import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.*;
import android.widget.*;

public final class StudyAIActivity extends CampusScreen {
    private LinearLayout body;
    private EditText question;
    private TextView answer,ask,modelLabel,disclosure,copy;
    private StudyAI config,active;
    private boolean pending;
    private TextView apply;
    private String choices="";

    static void settings(Context c) {
        c.startActivity(new Intent(c,StudyAIActivity.class).putExtra("settings",true));
    }

    private int dp(int n){return Ui.dp(this,n);}
    private TextView text(String value,int size,boolean strong) {
        TextView view=Ui.text(this,size,strong?Ui.text(this):Ui.sub(this),strong);
        view.setText(value);
        body.addView(view,Ui.margin(Ui.lp(-1,-2),0,dp(12),0,dp(6)));
        return view;
    }

    private EditText input(String placeholder,String value,int type) {
        EditText e=Sheets.input(this,placeholder,value);
        e.setInputType(type);
        e.setSaveEnabled(false);
        e.setHintTextColor(Ui.sub(this));
        e.setBackground(Ui.round(this,Ui.cardColor(this),14));
        if(android.os.Build.VERSION.SDK_INT>=26)e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.addView(e,Ui.lp(-1,-2));
        return e;
    }
    private TextView action(String title,boolean primary,Runnable callback){
        TextView b=Ui.lifeAction(this,title,primary);
        b.setOnClickListener(v->callback.run());
        body.addView(b,Ui.margin(Ui.lp(-1,dp(48)),0,dp(14),0,0));
        return b;
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean settings=getIntent().getBooleanExtra("settings",false);
        LinearLayout root=Ui.col(this);
        root.setBackgroundColor(Ui.bg(this));
        root.setPadding(dp(18),dp(14),dp(18),dp(8));
        LinearLayout header=Ui.row(this);
        TextView title=Ui.text(this,23,Ui.text(this),true);
        title.setText(settings?"AI 设置":"AI 答题");
        header.addView(title,Ui.lp(0,-2,1));
        TextView close=Ui.text(this,16,Ui.BLUE,true);
        close.setGravity(Gravity.CENTER);
        close.setText(settings?"取消":"完成");
        close.setOnClickListener(v->finish());
        header.addView(close,Ui.lp(dp(62),dp(44)));
        root.addView(header);
        ScrollView scroll=new ScrollView(this);
        body=Ui.col(this);
        body.setPadding(0,0,0,dp(40));
        scroll.addView(body);
        root.addView(scroll,Ui.lp(-1,0,1));
        setContentView(root);
        if(settings)buildSettings();
        else {
            buildQuestion();
            pending=saved==null && question.length()>0;
        }
    }
    private interface Change { void after(); }
    private void watch(EditText field, Change callback) {
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){callback.after();}
        });
    }

    private void buildSettings(){
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        StudyAI old=Creds.studyConfig(this);
        text("OpenAI 兼容接口",16,true);
        EditText address=input("https://服务地址/v1",old.address,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        text("模型名称",15,true);
        EditText model=input("填写服务商提供的模型名",old.model,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text("API Key",15,true);
        EditText key=input("填写自己的密钥",old.key,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView endpoint=text("",13,false);
        Runnable update=()->{
            java.net.URL url=new StudyAI(address.getText().toString(),"","").endpoint();
            endpoint.setText(url==null?"支持 HTTPS 基础地址或完整 Chat Completions 地址。":"实际请求地址\n"+url);
        };
        watch(address,()->{key.setText("");update.run();});
        update.run();
        text("密钥加密保存在本机。修改地址后请重新输入密钥。模型服务可能按用量收费。",13,false);
        action("保存设置",true,()->{
            StudyAI value=new StudyAI(address.getText().toString(),model.getText().toString(),key.getText().toString());
            if(!value.valid()){toast(StudyAI.INVALID);return;}
            try{store(value.encode());}catch(Exception ignored){toast("配置保存失败");}
        });
        action("清除本机配置",false,()->new AlertDialog.Builder(this).setTitle("清除模型地址、名称和密钥？")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,i)->store("")).show());
    }
    private void store(String json) {
        if(Creds.storeStudyConfig(this,json)){toast(json.isEmpty()?"配置已清除":"配置已保存");finish();}
        else toast("本机加密存储不可用，配置未保存。");
    }
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private void buildQuestion(){
        modelLabel=action("AI 设置",false,()->settings(this));
        text("题目与选项",16,true);
        question=input("粘贴或输入题目，附上完整选项",getIntent().getStringExtra("question"),
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        question.setSingleLine(false);
        question.setMinLines(5);
        question.setGravity(Gravity.TOP|Gravity.START);
        disclosure=text("",13,false);
        ask=action("确认发送并解析",true,this::submit);
        text("参考答案与解析 · 请自行核对",15,true);
        answer=text("",16,false);
        answer.setTextIsSelectable(true);
        answer.setTextColor(Ui.text(this));
        copy=action("复制解析",false,()->{
            ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("解析",answer.getText()));toast("已复制");}
        });
        copy.setVisibility(View.GONE);
        apply=action("填入空白选项",false,()->new AlertDialog.Builder(this)
                .setMessage("只填入匹配的空白选择题。平台可能自动保存，请先核对。不会交卷。")
                .setNegativeButton("取消",null).setPositiveButton("确认填入",(d,i)->{
                    setResult(RESULT_OK,new Intent().putExtra("choices",choices).putExtra("page",getIntent().getIntExtra("page",-1)));
                    finish();
                }).show());
        apply.setVisibility(View.GONE);
        watch(question,()->{pending=false;answer.setText("");copy.setVisibility(View.GONE);apply.setVisibility(View.GONE);});
    }
    @Override protected void onResume(){
        super.onResume();
        if(modelLabel==null || active!=null)return;
        config=Creds.studyConfig(this);
        modelLabel.setText(config.valid()?config.model+"  ·  AI 设置":"先配置 AI 接口");
        disclosure.setText("只将上方题目发送给 "+(config.valid()?config.endpoint().getHost():"你配置的模型服务")+"。请先删除个人信息，并遵守课程规则。");
        if(pending && config.valid()){
            pending=false;
            submit();
        }
    }
    private void busy(boolean value){
        question.setEnabled(!value);
        modelLabel.setEnabled(!value);
        ask.setText(value?"停止请求":"确认发送并解析");
    }
    private void submit(){
        if(active!=null){ active.cancel();active=null;busy(false);answer.setText("已停止");return; }
        if(!config.valid()){settings(this);return;}
        String input=question.getText().toString().trim();
        if(input.isEmpty()||input.length()>12000){toast("请输入题目和选项，最多 12000 个字符。");return;}
        StudyAI job=new StudyAI(config.address,config.model,config.key);
        active=job;
        busy(true);
        answer.setText("正在请求模型…");
        copy.setVisibility(View.GONE);
        apply.setVisibility(View.GONE);
        new Thread(()->{
            String result=job.ask(input);
            runOnUiThread(()->{
                if(active!=job || isFinishing() || isDestroyed())return;
                active=null;busy(false);answer.setText(result);copy.setVisibility(View.VISIBLE);
                if(input.equals(getIntent().getStringExtra("question"))){
                    StringBuilder codes=new StringBuilder();
                    for(String line:result.split("\n"))if(line.trim().matches("【第[1-9][0-9]*题】 *[A-H]{1,8}"))codes.append(line.trim()).append('\n');
                    choices=codes.toString();
                    if(!choices.isEmpty() && choices.length()<12000)apply.setVisibility(View.VISIBLE);
                }
            });
        }).start();
    }
    @Override protected void onDestroy(){
        if(active!=null)active.cancel();
        super.onDestroy();
    }
}