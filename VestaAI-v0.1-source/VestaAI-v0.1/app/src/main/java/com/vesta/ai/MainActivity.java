package com.vesta.ai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.text.InputType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService storageWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService aiWorker = Executors.newSingleThreadExecutor();
    private volatile GigaChatClient giga;
    private Button gigaSettings;
    private TextView gigaStatus;
    private final AtomicBoolean scanRequested=new AtomicBoolean(false);
    private final AtomicBoolean scanExtended=new AtomicBoolean(false);
    private volatile String scanReport="";
    private volatile String gatewayUrl = "";
    private VestaKnowledgeBase knowledge;
    private final DialogueMemory conversation = new DialogueMemory();
    private volatile String gatewayToken = "";
    private Button gatewaySettings, askDeepSeek, voiceDeepSeek;
    private static final int REQUEST_AI_VOICE = 119;
    private volatile ElmConnection link;
    private volatile boolean running = false;
    private final AtomicInteger generation = new AtomicInteger();
    private final AtomicBoolean dtcRequested = new AtomicBoolean(false);
    private final StringBuilder diagnosticLog = new StringBuilder();
    private TextView status, rpm, coolant, lastUpdate, details, diagnosticView;
    private Button connect, disconnect, history, export, shareDiagnostic, readCodes, codeHistory, speakButton, serviceAdd, serviceShow, healthCheck;
    private TextView voiceStatus;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private static final String RUVOICE = "ru.kost.ruvoice";
    private int voiceGeneration = 0;
    private TextView voiceEngineStatus;
    private android.content.SharedPreferences voicePrefs(){return getSharedPreferences("voice_settings",MODE_PRIVATE);}
    private void voiceInfo(String text){voiceStatus.setText(text);if(voiceEngineStatus!=null)voiceEngineStatus.setText(text);}

    private volatile Double lastRpmValue, lastTempValue;
    private volatile long lastFactAt = 0L;
    private volatile String lastDtcRaw = null;
    private volatile long lastDtcAt = 0L;
    private static final int REQUEST_VOICE = 118;
    private static final long MAX_VOICE_FACT_AGE_MS = 7000L;
    private VehicleLogDb database;
    private SecureStore secure;
    private boolean rememberConversation=false;
    private boolean shareCan=false;
    private boolean alerts=false;
    private long lastHotSample=0;
    private int hotCount=0;
    private boolean hotWarned=false;
    private Button voiceLoopButton;
    private android.speech.SpeechRecognizer wake;
    private boolean wakeEnabled=false, aiBusy=false, foreground=false;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());

    private static final int REQUEST_BT = 44;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        database = new VehicleLogDb(getApplicationContext());
        secure=new SecureStore(this);
        try { knowledge = new VestaKnowledgeBase(getApplicationContext()); } catch(Exception e) { knowledge = null; }
        getWindow().setStatusBarColor(Color.rgb(15,19,28));
        getWindow().setNavigationBarColor(Color.rgb(15,19,28));
        buildShell();
        LinearLayout body=pages[0];
        hero(body);
        section(body,"ПРИБОРЫ", "Текущие данные двигателя");
        LinearLayout instruments=row(body);
        Gauge rpmGauge=new Gauge(false), tempGauge=new Gauge(true);
        instruments.addView(rpmGauge,weighted(dp(154))); instruments.addView(tempGauge,weighted(dp(154)));
        rpm=label(body,"— об/мин",14,MUTED); rpm.setVisibility(View.GONE);
        coolant=label(body,"— °C",14,MUTED); coolant.setVisibility(View.GONE);
        lastUpdate=label(body,"Последний замер: нет данных",12,MUTED);
        button(body,"🎙  Спросить Весту",true).setOnClickListener(v->{showPage(1);if(!aiBusy)startVoiceRecognition();});
        LinearLayout shortcuts=row(body);
        tile(shortcuts,"Диагностика","Ошибки и CAN",()->showPage(2));
        tile(shortcuts,"Сервис","Журнал ТО",()->showPage(4));
        homeConversation=label(card(body),"Последний разговор: пока нет",14,MUTED);
        body=pages[1];
        section(body,"ВАШ СОБЕСЕДНИК","Голос и текст · локальный или облачный ответ");
        LinearLayout orb=card(body);
        Orb orbView=new Orb();orb.addView(orbView,new LinearLayout.LayoutParams(-1,dp(106)));
        speakButton = button(orb,"🎙  Спросить Весту",true);
        speakButton.setOnClickListener(v -> startVoiceRecognition());
        voiceStatus = label(body,"Голос запускается…",12,0xffaab4c4);
        askDeepSeek = button(body,"💬 Поговорить с Вестой (текст)",true);
        askDeepSeek.setOnClickListener(v -> askDeepSeekDialog());
        voiceDeepSeek = button(body,"Начать новый разговор",false);
        voiceDeepSeek.setOnClickListener(v -> { conversation.clear(); if(chatLog!=null){chatLog.removeAllViews();label(chatLog,"Разговор",16,Color.WHITE);} homeConversation.setText("Последний разговор: пока нет"); voiceStatus.setText("Начат новый разговор."); });
        section(body,"БЫСТРЫЕ ВОПРОСЫ", "");
        LinearLayout prompts=row(body);tile(prompts,"Температура","ОЖ",()->askCloud("Какая сейчас температура двигателя?"));tile(prompts,"Ошибки","Двигатель",()->askCloud("Какие сохранённые ошибки двигателя?"));
        chatLog=card(body);label(chatLog,"Разговор",16,Color.WHITE);
                Button kbButton=button(body,"📖 Спросить по документации Весты",false);
        kbButton.setOnClickListener(v -> askKnowledgeDialog());
        body=pages[2];
        section(body,"ДИАГНОСТИКА","Только чтение · проверки на стоянке");
        LinearLayout modules=card(body);
        label(modules,"Двигатель · Mode 03",18,Color.WHITE);
        engineSummary=label(modules,"Состояние неизвестно · прочитайте ошибки",13,MUTED);
        readCodes = button(body,"Прочитать ошибки двигателя",false);
        readCodes.setEnabled(false);
        readCodes.setOnClickListener(v -> requestEngineCodes());
        canSummary=label(card(body),"CAN: отчёт ещё не получен",14,MUTED);
        Button scan=button(body,"Профильная диагностика CAN",true);
        scan.setOnClickListener(v -> {
            if(!running||link==null){new AlertDialog.Builder(this).setMessage("Сначала подключи ELM327.").setPositiveButton("OK",null).show();return;}
            new AlertDialog.Builder(this).setTitle("Поиск блоков CAN").setMessage("Только на стоянке: двигатель выключен, зажигание включено, ручник затянут. Обычный поиск — чтение. Расширенный — дополнительно временные диагностические сессии, могут загораться индикаторы. Не запускай двигатель до конца поиска. Никакого стирания, кодирования или управления. Не запускай другие сканеры.").setNegativeButton("Отмена",null).setNeutralButton("Расширенный",(d,w)->new AlertDialog.Builder(this).setTitle("Диагностические сессии").setMessage("Подтверди: автомобиль стоит, двигатель выключен, ручник затянут. Не двигайся. При ошибке отключи адаптер, выключи зажигание. Сессии SRS исключены.").setNegativeButton("Отмена",null).setPositiveButton("Подтверждаю",(dd,ww)->{scanExtended.set(true);scanRequested.set(true);}).show()).setPositiveButton("Обычный",(d,w)->{scanExtended.set(false);scanRequested.set(true);}).show();
        });
        Button scanLast=button(body,"Последний отчёт диагностики",false);
        scanLast.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("CAN отчёт").setMessage(scanReport.isEmpty()?"Поиск ещё не выполнялся":scanReport).setPositiveButton("OK",null).show());
        Button shareScan=button(body,"Поделиться отчётом CAN",false);
        shareScan.setOnClickListener(v->{if(scanReport.isEmpty()){new AlertDialog.Builder(this).setMessage("Сначала выполни диагностику.").setPositiveButton("OK",null).show();return;}new AlertDialog.Builder(this).setMessage("Отчёт содержит исходные ответы ЭБУ. Проверь их перед отправкой.").setNegativeButton("Отмена",null).setPositiveButton("Поделиться",(d,w)->{android.content.Intent send=new android.content.Intent(android.content.Intent.ACTION_SEND);send.setType("text/plain");send.putExtra(android.content.Intent.EXTRA_TEXT,scanReport);startActivity(android.content.Intent.createChooser(send,"Отчёт CAN"));}).show();});
        Button analyze=button(body,"Обсудить последний CAN отчёт с ИИ",false);
        analyze.setOnClickListener(v->{if(scanReport.isEmpty()){new AlertDialog.Builder(this).setMessage("Сначала выполни поиск CAN.").setPositiveButton("OK",null).show();return;}new AlertDialog.Builder(this).setMessage("Отправить последний отчёт CAN в облако? Имена блоков не подтверждены.").setNegativeButton("Нет",null).setPositiveButton("Отправить",(di,w)->{shareCan=true;showPage(1);askCloud("Объясни последний отчёт CAN и ограничения диагностики");}).show();});
        codeHistory = button(body,"История ответов DTC",false);
        codeHistory.setOnClickListener(v -> showCodeHistory());
        label(body,"Mode 03: сохранённые ошибки только двигателя. Пустой/неоднозначный ответ не считается отсутствием ошибок. Ничего не стираем.",12,0xffaab4c4);
        section(body,"ЭЛЕКТРОННЫЕ БЛОКИ","Статус поддержки, не результаты проверки");
        String[] moduleNames={"AMT","ABS / ESP","SRS","BCM","ЭУР","Комбинация приборов","Климат","STAG-200"};
        LinearLayout moduleRow=null;
        for(int i=0;i<moduleNames.length;i++){if(i%2==0){moduleRow=row(body);spacer(body,6);}LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setPadding(dp(10),dp(10),dp(10),dp(10));item.setBackground(surface(PANEL,BG,0xff345267,16));moduleRow.addView(item,weighted(-2));item.setMinimumHeight(dp(88));label(item,moduleNames[i],15,Color.WHITE);label(item,i==7?"Отдельный интерфейс":"Не идентифицирован",12,MUTED);}
        healthCheck=button(body,"Оценить доступные данные",false);healthCheck.setOnClickListener(v->showHealth());
        body=pages[3];
        section(body,"ТЕЛЕМЕТРИЯ","Реальные замеры · текущий сеанс");
        LinearLayout graphs=card(body);label(graphs,"Обороты · об/мин",16,Color.WHITE);graphs.addView(new Trace(false),new LinearLayout.LayoutParams(-1,dp(145)));
        label(graphs,"Охлаждающая жидкость · °C",16,Color.WHITE);graphs.addView(new Trace(true),new LinearLayout.LayoutParams(-1,dp(145)));
        label(body,"Скорость отображается на главном экране при поддержке PID 010D. Напряжение и коррекции пока не считываются.",13,MUTED);
        history = button(body,"История измерений",false);
        history.setOnClickListener(v -> showHistory());
        export = button(body,"Поделиться CSV (до 300 измерений)",false);
        export.setOnClickListener(v -> exportCsv());
        body=pages[4];
        section(body,"ОБСЛУЖИВАНИЕ","Локальный журнал автомобиля");
        LinearLayout serviceCard=card(body);label(serviceCard,"Ближайшее ТО",19,Color.WHITE);label(serviceCard,"Пробег и срок ТО не заданы. Не рассчитываются автоматически.",14,MUTED);
        serviceAdd=button(body,"+  Добавить запись",true);
        serviceAdd.setOnClickListener(v->addMaintenanceDialog());
        serviceShow=button(body,"Журнал обслуживания",false);
        serviceShow.setOnClickListener(v->showMaintenance());
        servicePreview=label(card(body),"Загрузка журнала…",14,MUTED);
        body=pages[5];
        section(body,"ПОДКЛЮЧЕНИЯ","Настройки и приватность");
        status=label(card(body),"● Не подключено",15,MUTED);
        connect = button(body,"Выбрать ELM327 и подключиться",true);
        disconnect = button(body,"Отключиться",false);
        connect.setOnClickListener(v -> selectAdapter());
        disconnect.setOnClickListener(v -> stopConnection());
        disconnect.setEnabled(false);
        gigaStatus=label(body,"GigaChat: не подключён",14,0xffaab4c4);
        gigaSettings = button(body,"⚙ GigaChat — личный бесплатный режим",true);
        gigaSettings.setOnClickListener(v -> configureGiga());
        gatewaySettings = button(body,"⚙ Другой ИИ через шлюз (может быть платным)",false);
        gatewaySettings.setOnClickListener(v -> configureGateway());
        Button memoryButton=button(body,"Память и приватность",false);
        memoryButton.setOnClickListener(v->memorySettings());
        LinearLayout voiceCard=card(body);
        label(voiceCard,"ГОЛОС ВЕСТЫ",18,Color.WHITE);
        voiceEngineStatus=label(voiceCard,"Подготовка синтеза…",13,MUTED);
        button(voiceCard,"Настроить голос",false).setOnClickListener(v->showVoiceSettings());
        button(voiceCard,"Прослушать голос",true).setOnClickListener(v->testVoice());
        button(voiceCard,"Переподключить голос",false).setOnClickListener(v->initializeVoice());
        voiceLoopButton=button(body,"Голосовая активация (экран открыт): выключена",false);
        voiceLoopButton.setOnClickListener(v->toggleWake());
        android.widget.CheckBox warning=new android.widget.CheckBox(this);warning.setText("Голосовое предупреждение: высокая температура ОЖ");body.addView(warning);warning.setOnCheckedChangeListener((b1,on)->alerts=on);
        label(body,"После настройки GigaChat или шлюза голосовые и текстовые вопросы могут отправляться в облако вместе с ограниченной телеметрией, справкой, недавними и подходящими сохранёнными репликами. Журнал обслуживания остаётся локальным. Отключить облако можно в настройках.",12,0xffaab4c4);
        Button carButton=button(body,"Профиль и техническая библиотека",false);carButton.setOnClickListener(v->showCarProfile());
        details=label(card(body),"Режим: только чтение PID 010C / 0105.",13,MUTED);
        Button logButton=button(body,"Журнал подключения",false);
        LinearLayout logPanel=card(body);logPanel.setVisibility(View.GONE);logButton.setOnClickListener(v->logPanel.setVisibility(logPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        diagnosticView = label(logPanel,"Журнал пока пуст. Выберите ELM327.",12,0xffaab4c4);
        spacer(body,8);
        shareDiagnostic = button(logPanel,"Поделиться журналом подключения",false);
        shareDiagnostic.setOnClickListener(v -> shareDiagnostics());
        showPage(0);
        storageWorker.execute(()->{try{lastDtcRaw=database.mostRecentDtcRaw();}catch(Exception ignored){} });
        initializeVoice();
        restorePrivate();
        askBluetoothPermission();
    }
    private static final int BG=0xff09131e, PANEL=0xff142635, ACCENT=0xff59e5ee, MUTED=0xffa8bdce;
    private final LinearLayout[] pages=new LinearLayout[6];
    private final ScrollView[] screens=new ScrollView[6];
    private final TextView[] tabs=new TextView[5];
    private TextView cloudChip, elmChip, pageTitle, homeConversation, servicePreview, engineSummary, canSummary, alertBanner;
    private LinearLayout chatLog;
    private final java.util.ArrayList<View> plots=new java.util.ArrayList<>();
    private final java.util.ArrayList<Double> rpmSamples=new java.util.ArrayList<>(), tempSamples=new java.util.ArrayList<>();
    private long plottedAt;
    private int currentPage;
    private android.graphics.drawable.GradientDrawable surface(int top,int bottom,int stroke,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});d.setCornerRadius(dp(radius));d.setStroke(dp(1),stroke);return d;
    }
    private LinearLayout.LayoutParams weighted(int height){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,height,1);p.setMargins(dp(3),0,dp(3),0);return p;}
    private LinearLayout row(LinearLayout p){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);p.addView(l,new LinearLayout.LayoutParams(-1,-2));return l;}
    private LinearLayout card(LinearLayout p){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(14),dp(12),dp(14),dp(12));l.setBackground(surface(0xff1b3444,0xff101e2c,0xff345267,20));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(7));p.addView(l,lp);return l;}
    private void section(LinearLayout p,String title,String subtitle){TextView t=label(p,title,13,ACCENT);t.setTypeface(null,android.graphics.Typeface.BOLD);if(!subtitle.isEmpty())label(p,subtitle,13,MUTED);spacer(p,8);}
    private void tile(LinearLayout r,String title,String subtitle,Runnable action){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(12),dp(12),dp(12),dp(12));l.setBackground(surface(0xff203848,0xff122330,0xff345267,16));r.addView(l,weighted(-2));l.setMinimumHeight(dp(76));label(l,title,16,Color.WHITE);label(l,subtitle,12,MUTED);l.setClickable(true);l.setFocusable(true);l.setOnClickListener(v->action.run());}
    private void buildShell(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        LinearLayout head=row(root);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(dp(16),dp(10),dp(12),dp(4));
        LinearLayout brand=new LinearLayout(this);brand.setOrientation(LinearLayout.VERTICAL);head.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView logo=label(brand,"V  Vesta AI",27,Color.WHITE);logo.setTypeface(null,android.graphics.Typeface.BOLD);pageTitle=label(brand,"LADA Vesta SW · 1.7.2",12,MUTED);
        TextView gear=new TextView(this);gear.setText("⚙");gear.setTextColor(ACCENT);gear.setTextSize(27);gear.setGravity(Gravity.CENTER);gear.setContentDescription("Настройки");gear.setBackground(surface(PANEL,BG,0xff345267,16));head.addView(gear,new LinearLayout.LayoutParams(dp(52),dp(52)));gear.setOnClickListener(v->showPage(5));
        LinearLayout chips=row(root);chips.setPadding(dp(12),0,dp(12),dp(5));cloudChip=chip(chips,"GigaChat · офлайн",()->showPage(5));elmChip=chip(chips,"ELM327 · нет связи",()->showPage(5));
        alertBanner=label(root,"",14,0xffffc784);alertBanner.setPadding(dp(14),dp(4),dp(14),dp(4));alertBanner.setVisibility(View.GONE);
        android.widget.FrameLayout host=new android.widget.FrameLayout(this);root.addView(host,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<pages.length;i++){ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setClipToPadding(false);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(14),dp(6),dp(14),dp(14));sc.addView(body,new ScrollView.LayoutParams(-1,-2));host.addView(sc,new android.widget.FrameLayout.LayoutParams(-1,-1));sc.setVisibility(View.GONE);pages[i]=body;screens[i]=sc;}
        LinearLayout nav=row(root);nav.setPadding(dp(5),dp(5),dp(5),dp(7));nav.setBackground(surface(0xff192d3d,0xff0f1d2a,0xff345267,20));String[] names={"Главная","Веста","Диагн.","Данные","Сервис"};int[] iconIds={R.drawable.nav_home,R.drawable.nav_voice,R.drawable.nav_diag,R.drawable.nav_data,R.drawable.nav_service};String[] desc={"Главная","Веста","Диагностика","Телеметрия","Сервис"};
        for(int i=0;i<5;i++){final int index=i;TextView t=new TextView(this);t.setText(names[i]);t.setTextSize(11);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(7),0,dp(5));t.setCompoundDrawablesWithIntrinsicBounds(0,iconIds[i],0,0);t.setCompoundDrawablePadding(dp(3));t.setContentDescription(desc[i]);t.setFocusable(true);nav.addView(t,weighted(dp(60)));t.setOnClickListener(v->showPage(index));tabs[i]=t;}
        setContentView(root);
    }
    private TextView chip(LinearLayout r,String title,Runnable action){TextView t=new TextView(this);t.setText(title);t.setTextColor(MUTED);t.setTextSize(12);t.setGravity(Gravity.CENTER);t.setPadding(dp(4),dp(4),dp(4),dp(4));t.setBackground(surface(PANEL,BG,0xff345267,18));r.addView(t,weighted(dp(48)));t.setOnClickListener(v->action.run());t.setFocusable(true);return t;}
    private void showPage(int index){currentPage=index;String[] titles={"LADA Vesta SW · 1.7.2","Голосовой помощник","Диагностика","Телеметрия","Обслуживание","Настройки · 1.7.2"};pageTitle.setText(titles[index]);for(int i=0;i<screens.length;i++)screens[i].setVisibility(i==index?View.VISIBLE:View.GONE);for(int i=0;i<tabs.length;i++){tabs[i].setTextColor(i==index?ACCENT:MUTED);tabs[i].setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(i==index?ACCENT:MUTED));tabs[i].setBackground(i==index?surface(0xff254857,0xff193141,0xff427d8a,14):null);tabs[i].setSelected(i==index);}if(index==4)refreshService();}
    @Override public void onBackPressed(){if(currentPage!=0)showPage(0);else super.onBackPressed();}
    private RoadScene roadScene;
    private volatile Double roadSpeed;
    private volatile long roadSpeedAt;
    private Double freshSpeed(){long age=android.os.SystemClock.elapsedRealtime()-roadSpeedAt;return live()&&roadSpeedAt>0&&age>=0&&age<6000?roadSpeed:null;}
    private void hero(LinearLayout p){
        LinearLayout scene=card(p); RoadScene picture=new RoadScene(); roadScene=picture; scene.addView(picture,new LinearLayout.LayoutParams(-1,dp(144)));
        label(scene,"Фары и двери: данные BCM пока недоступны",12,MUTED);
        spacer(p,8);
    }
    private final class RoadScene extends View {
        final android.graphics.Bitmap still=android.graphics.BitmapFactory.decodeResource(getResources(),R.drawable.cockpit_car), car=android.graphics.BitmapFactory.decodeResource(getResources(),R.drawable.cockpit_car_layer), landscape=android.graphics.BitmapFactory.decodeResource(getResources(),R.drawable.karelia_panorama);
        final android.graphics.Paint paint=new android.graphics.Paint(3); float offset=0; long previous=0;
        RoadScene(){super(MainActivity.this);setContentDescription("Иллюстрация Весты; движение по данным скорости");setBackground(surface(PANEL,BG,0xff345267,20));setClipToOutline(true);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
            Double speed=freshSpeed();boolean moving=speed!=null&&speed>0;long now=android.os.SystemClock.elapsedRealtime();float dt=previous==0?0:Math.min(0.1f,(now-previous)/1000f);previous=now;
            if(moving){float tile=h*landscape.getWidth()/landscape.getHeight();offset=(offset+(float)Math.min(180,12+speed*1.3)*getResources().getDisplayMetrics().density*dt)%tile;
                for(float x=-offset;x<w;x+=tile)c.drawBitmap(landscape,null,new android.graphics.RectF(x,0,x+tile,h),paint);
                drawCover(c,car,w,h);
            }else{offset=0;drawCover(c,still,w,h);}
            String state=moving?String.format(java.util.Locale.US,"%.0f км/ч · движение",speed):speed!=null?"0 км/ч · стоянка":live()&&lastRpmValue!=null&&lastRpmValue>0?"Двигатель работает · скорость неизвестна":"Скорость: нет данных";
            paint.setColor(0xcc09131e);c.drawRoundRect(dp(7),h-dp(32),w-dp(7),h-dp(5),dp(9),dp(9),paint);paint.setColor(Color.WHITE);paint.setTextSize(dp(12));c.drawText(state,dp(14),h-dp(14),paint);
            if(foreground&&currentPage==0)postInvalidateDelayed(moving?33:500);
        }
        private void drawCover(android.graphics.Canvas c,android.graphics.Bitmap b,float w,float h){
            float scale=Math.max(w/b.getWidth(),h/b.getHeight());
            float bw=b.getWidth()*scale,bh=b.getHeight()*scale;
            c.drawBitmap(b,null,new android.graphics.RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),paint);
        }
        @Override protected void onVisibilityChanged(View v,int visibility){super.onVisibilityChanged(v,visibility);if(visibility==View.VISIBLE)invalidate();}
    }

    private void refreshService(){if(servicePreview==null)return;storageWorker.execute(()->{try{String result=database.recentService(5);runOnUiThread(()->{if(!isDestroyed())servicePreview.setText(result);});}catch(Exception ex){runOnUiThread(()->servicePreview.setText("Журнал недоступен"));}});}
    private boolean live(){long now=System.currentTimeMillis();return running&&link!=null&&lastFactAt>0&&now>=lastFactAt&&now-lastFactAt<=MAX_VOICE_FACT_AGE_MS;}
    private final Runnable dashboardTick=new Runnable(){public void run(){if(isDestroyed()||isFinishing())return;boolean fresh=live();String cs=gigaStatus.getText().toString();boolean online=giga!=null&&!giga.exhausted()&&!cs.contains("не выполнен")&&!cs.contains("Ошибка");cloudChip.setText(online?"● GigaChat · готов":"○ GigaChat · настройки");cloudChip.setTextColor(online?0xff8ceac6:MUTED);elmChip.setText(fresh?"● ELM327 · данные":running?"○ ELM327 · ожидание":"○ ELM327 · офлайн");elmChip.setTextColor(fresh?0xff8ceac6:MUTED);if(hotWarned&&alerts){alertBanner.setText(fresh?"Высокая температура ОЖ · проверь двигатель":"Предыдущее предупреждение ОЖ · нет актуальных данных");alertBanner.setVisibility(View.VISIBLE);}else alertBanner.setVisibility(View.GONE);if(fresh&&lastFactAt!=plottedAt){plottedAt=lastFactAt;rpmSamples.add(lastRpmValue);tempSamples.add(lastTempValue);if(rpmSamples.size()>60){rpmSamples.remove(0);tempSamples.remove(0);}}else if(!fresh&&!rpmSamples.isEmpty()&&(rpmSamples.get(rpmSamples.size()-1)!=null||tempSamples.get(tempSamples.size()-1)!=null)){rpmSamples.add(null);tempSamples.add(null);if(rpmSamples.size()>60){rpmSamples.remove(0);tempSamples.remove(0);}}canSummary.setText(scanReport.isEmpty()?"CAN: отчёт ещё не получен":"CAN: отчёт доступен · профили требуют сверки");for(View v:plots)v.invalidate();if(roadScene!=null&&currentPage==0)roadScene.invalidate();handler.postDelayed(this,1000);}};
    private class Orb extends View{
        final android.graphics.Paint p=new android.graphics.Paint(3);
        Orb(){super(MainActivity.this);plots.add(this);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(android.graphics.Canvas c){float x=getWidth()/2f,y=getHeight()/2f,r=dp(40);p.setShader(new android.graphics.RadialGradient(x,y,r*1.5f,new int[]{0xff254b60,0xff0e2634,0x00132936},null,android.graphics.Shader.TileMode.CLAMP));c.drawCircle(x,y,r*1.5f,p);p.setShader(null);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(ACCENT);c.drawCircle(x,y,r,p);p.setStrokeWidth(dp(3));p.setStrokeCap(android.graphics.Paint.Cap.ROUND);for(int i=-13;i<=13;i++){if(Math.abs(i)<7)continue;float h=dp(4+(13-Math.abs(i))*2);c.drawLine(x+i*dp(8),y-h,x+i*dp(8),y+h,p);}p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(Color.WHITE);c.drawRoundRect(x-dp(8),y-dp(18),x+dp(8),y+dp(6),dp(8),dp(8),p);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(2));c.drawArc(x-dp(14),y-dp(9),x+dp(14),y+dp(14),0,180,false,p);c.drawLine(x,y+dp(14),x,y+dp(21),p);c.drawLine(x-dp(7),y+dp(21),x+dp(7),y+dp(21),p);p.setStyle(android.graphics.Paint.Style.FILL);}
    }
    private class Gauge extends View{
        final boolean temp;final android.graphics.Paint p=new android.graphics.Paint(3);
        Gauge(boolean temp){super(MainActivity.this);this.temp=temp;setBackground(surface(0xff1d3546,0xff101c29,0xff345267,20));plots.add(this);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),cx=w/2,cy=h*.48f,r=Math.min(w*.36f,h*.32f);Double value=live()?(temp?lastTempValue:lastRpmValue):null;p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeWidth(dp(8));p.setColor(0xff30495d);android.graphics.RectF box=new android.graphics.RectF(cx-r,cy-r,cx+r,cy+r);c.drawArc(box,140,260,false,p);if(value!=null){p.setShader(new android.graphics.LinearGradient(cx-r,cy+r,cx+r,cy-r,0xff2789da,ACCENT,android.graphics.Shader.TileMode.CLAMP));c.drawArc(box,140,(float)(260*Math.max(0,Math.min(1,value/(temp?140:7000)))),false,p);p.setShader(null);}p.setStrokeWidth(dp(1));p.setColor(0xff688598);for(int i=0;i<=10;i++){double a=Math.toRadians(140+i*26);float inner=r-dp(9);c.drawLine(cx+(float)Math.cos(a)*inner,cy+(float)Math.sin(a)*inner,cx+(float)Math.cos(a)*(inner-dp(5)),cy+(float)Math.sin(a)*(inner-dp(5)),p);}p.setStyle(android.graphics.Paint.Style.FILL);p.setTextAlign(android.graphics.Paint.Align.CENTER);p.setColor(Color.WHITE);p.setTextSize(dp(30));p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);String n=value==null?"—":String.format(Locale.US,"%.0f",value);c.drawText(n,cx,cy+dp(4),p);p.setTypeface(android.graphics.Typeface.DEFAULT);p.setTextSize(dp(12));p.setColor(MUTED);c.drawText(temp?"°C":"об/мин",cx,cy+dp(22),p);c.drawText(temp?"Охл. жидкость":"Обороты",cx,h-dp(10),p);String desc=(temp?"Температура ОЖ ":"Обороты ")+(value==null?"нет актуальных данных":n);if(!desc.contentEquals(getContentDescription()==null?"":getContentDescription()))setContentDescription(desc);}
    }
    private class Trace extends View{
        final boolean temp;final android.graphics.Paint p=new android.graphics.Paint(3);Trace(boolean temp){super(MainActivity.this);this.temp=temp;plots.add(this);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);java.util.List<Double> a=temp?tempSamples:rpmSamples;float w=getWidth(),h=getHeight(),left=dp(38),bottom=h-dp(22),top=dp(12);double max=temp?140:7000,min=temp?-40:0;for(Double x:a)if(x!=null){max=Math.max(max,x);min=Math.min(min,x);}p.setTextSize(dp(11));p.setStrokeWidth(dp(1));for(int i=0;i<=4;i++){float y=top+(bottom-top)*i/4;p.setColor(0xff344c5d);c.drawLine(left,y,w-dp(8),y,p);p.setColor(MUTED);c.drawText(String.format(Locale.US,"%.0f",min+(max-min)*(4-i)/4),0,y+dp(4),p);}if(a.size()<2){p.setColor(MUTED);p.setTextSize(dp(13));c.drawText("Недостаточно замеров",left+dp(8),h/2,p);return;}p.setColor(ACCENT);p.setStrokeWidth(dp(2));for(int i=1;i<a.size();i++){Double x=a.get(i-1),y=a.get(i);if(x==null||y==null)continue;float x1=left+(w-left-dp(8))*(i-1)/(a.size()-1),x2=left+(w-left-dp(8))*i/(a.size()-1);c.drawLine(x1,(float)(bottom-(bottom-top)*(x-min)/(max-min)),x2,(float)(bottom-(bottom-top)*(y-min)/(max-min)),p);}p.setColor(MUTED);p.setTextSize(dp(11));c.drawText("Последние замеры · не шкала времени",left,h-dp(4),p);}
    }
    private int dp(int n) { return (int)(getResources().getDisplayMetrics().density*n+0.5f); }
    private void spacer(LinearLayout parent,int height) { View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(height))); }
    private TextView label(LinearLayout p,String s,int size,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.START);
        p.addView(t,new LinearLayout.LayoutParams(-1,-2)); return t;
    }
    private Button button(LinearLayout p,String title,boolean primary) {
        Button b=new Button(this); b.setText(title); b.setAllCaps(false); b.setTextColor(primary ? Color.WHITE : 0xffcbd5e1);
        b.setBackgroundTintList(null);android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();states.addState(new int[]{-android.R.attr.state_enabled},surface(0xff15212c,0xff101922,0xff273745,17));states.addState(new int[]{android.R.attr.state_pressed},surface(0xff376b79,0xff254958,ACCENT,17));states.addState(new int[]{},surface(primary?0xff235b6b:0xff1b3344,primary?0xff123747:0xff122330,primary?0xff58dbe5:0xff345267,17));b.setBackground(states);b.setTextSize(15);b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setMinHeight(dp(52));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));p.addView(b,lp);return b;
    }
    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    }
    private void askBluetoothPermission() {
        if (!hasBluetoothPermission()) requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BT);
    }
    private void selectAdapter() {
        if (!hasBluetoothPermission()) { askBluetoothPermission(); return; }
        BluetoothManager mgr=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter bt=mgr==null ? null:mgr.getAdapter();
        if (bt==null || !bt.isEnabled()) { new AlertDialog.Builder(this).setMessage("Включите Bluetooth и заранее сопрягите ELM327 через настройки Android.").setPositiveButton("OK",null).show(); return; }
        Set<BluetoothDevice> paired=bt.getBondedDevices();
        if (paired==null || paired.isEmpty()) { new AlertDialog.Builder(this).setMessage("Нет сопряжённых Bluetooth-устройств. Сопрягите ELM327 в настройках телефона.").setPositiveButton("OK",null).show(); return; }
        List<BluetoothDevice> devs=new ArrayList<>(paired);
        String[] names=new String[devs.size()];
        for(int i=0;i<devs.size();i++) { BluetoothDevice d=devs.get(i); String n=d.getName(); names[i]=(n==null?"Без имени":n)+" · "+d.getAddress(); }
        new AlertDialog.Builder(this).setTitle("Выберите свой ELM327").setItems(names,(dlg,which)->startConnection(devs.get(which))).setNegativeButton("Отмена",null).show();
    }
    private void updateStatus(String value,int color) { runOnUiThread(()->status.setTextColor(color)); runOnUiThread(()->status.setText(value)); }
    private void clearValues() { roadSpeed=null;roadSpeedAt=0; runOnUiThread(()->{hotCount=0;lastHotSample=0;}); lastRpmValue=null;lastTempValue=null;lastFactAt=0L; runOnUiThread(()->{rpm.setText("— об/мин");coolant.setText("— °C");lastUpdate.setText("Последний замер: нет текущих данных");}); }
    private void startConnection(BluetoothDevice device) {
        stopConnection();
        final int token = generation.incrementAndGet();
        running = true;
        connect.setEnabled(false);
        disconnect.setEnabled(true);
        readCodes.setEnabled(false);
        dtcRequested.set(false);
        scanRequested.set(false); scanExtended.set(false);
        scanReport="";
        engineSummary.setText("Состояние неизвестно · прочитайте ошибки");
        rpmSamples.clear();tempSamples.clear();plottedAt=0;
        synchronized (diagnosticLog) { diagnosticLog.setLength(0); }
        appendDiagnostic("Начало новой попытки подключения");
        clearValues();
        updateStatus("● Bluetooth: подключение…",0xffffb86b);
        details.setText("Открытие RFCOMM и настройка ELM327…");
        worker.execute(() -> {
            if (!isCurrent(token)) return;
            ElmConnection c = new ElmConnection();
            c.setListener(message -> { if (isCurrent(token)) appendDiagnostic(message); });
            link = c;
            try {
                appendDiagnostic("Подключаем Bluetooth RFCOMM");
                c.connect(device);
                if (!isCurrent(token)) return;
                appendDiagnostic("Инициализация ELM завершена, опрашиваем ЭБУ");
                runOnUiThread(() -> { if (isCurrent(token)) details.setText("Bluetooth и ELM отвечают. Проверяем PID 010C/0105."); });
                updateStatus("● ЭБУ: проверяем ответ",0xffffb86b);
                runOnUiThread(() -> { if(isCurrent(token)) readCodes.setEnabled(true); });
                int misses=0;
                boolean speedAvailable=true;
                long lastSavedAt=0L;
                while (isCurrent(token)) {
                    if (scanRequested.getAndSet(false)) {
                        clearValues();
                        final String report;
                        try {
                            boolean extended=scanExtended.getAndSet(false);
                            if(extended){
                                Double parkedRpm=ElmProtocol.parse(c.command("010C",3500),0x0C);
                                Double parkedSpeed=RoadState.parseSpeed(c.command("010D",3500));
                                if(parkedRpm==null||parkedSpeed==null||parkedRpm!=0.0||parkedSpeed!=0.0)throw new java.io.IOException("Расширенный поиск запрещён: нужны подтверждённые 0 об/мин и 0 км/ч. Используй обычный поиск только на стоянке.");
                            }
                            report=CanBlockScan.scan(c::command,()->isCurrent(token),extended);
                        } catch(Exception ex) { scanReport="Диагностика прервана: "+ex.getMessage(); final String partial=scanReport;runOnUiThread(()->{if(generation.get()==token&&!isFinishing())new AlertDialog.Builder(this).setTitle("Поиск прерван").setMessage(partial).setPositiveButton("Закрыть",null).show();});throw ex; }
                        scanReport=report;
                        appendDiagnostic(report);
                        runOnUiThread(()->{if(isCurrent(token))new AlertDialog.Builder(this).setTitle("Результат поиска CAN").setMessage(report).setPositiveButton("Закрыть",null).show();});
                    }
                    if (dtcRequested.getAndSet(false)) readEngineCodes(c, token);
                    String rr=c.command("010C",3500);
                    Double r=ElmProtocol.parse(rr,0x0C);
                    String tt=c.command("0105",3500);
                    Double t=ElmProtocol.parse(tt,0x05);
                    if (isCurrent(token) && speedAvailable) {
                        String sr=c.command("010D",3500);
                        if(isCurrent(token)){roadSpeed=RoadState.parseSpeed(sr);roadSpeedAt=android.os.SystemClock.elapsedRealtime();if(sr.contains("NO DATA")||sr.trim().equals("?"))speedAvailable=false;}
                    }
                    if (r==null && t==null) {
                        misses++;
                        clearValues();
                        updateStatus("● ЭБУ не вернул данные",0xffffb86b);
                        final String replyInfo="Нет PID 010C/0105: RPM=" + safeShort(rr) + "; ОЖ=" + safeShort(tt);
                        appendDiagnostic(replyInfo);
                        runOnUiThread(() -> { if (isCurrent(token)) details.setText(replyInfo); });
                        if (misses>=3) throw new java.io.IOException("Нет пригодного ответа RPM/температуры за 3 цикла");
                    } else {
                        misses=0;
                        long observedAt=System.currentTimeMillis();
                        lastRpmValue=r; lastTempValue=t; lastFactAt=observedAt;
                        if (observedAt-lastSavedAt>=10000L) {
                            final long timestampToSave=observedAt;
                            final Double rpmToSave=r,coolantToSave=t;
                            lastSavedAt=observedAt;
                            storageWorker.execute(() -> {
                                try { database.add(timestampToSave,rpmToSave,coolantToSave); }
                                catch(Exception dbError) { appendDiagnostic("Ошибка SQLite: "+dbError.getClass().getSimpleName()+": "+dbError.getMessage()); }
                            });
                        }
                        final Double rpmVal=r,tempVal=t;
                        runOnUiThread(() -> {
                            if (!isCurrent(token)) return;
                            rpm.setText(rpmVal==null?"— об/мин":String.format(java.util.Locale.US,"%.0f об/мин",rpmVal));
                            coolant.setText(tempVal==null?"— °C":String.format(java.util.Locale.US,"%.0f °C",tempVal));
                            checkTemperature(tempVal);
                            lastUpdate.setText("Последний подтверждённый ответ: "+new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date()));
                        });
                        updateStatus("● Данные от ЭБУ",0xff58d6a5);
                        runOnUiThread(() -> { if (isCurrent(token)) details.setText("Данные от ЭБУ · локальная история · только чтение"); });
                    }
                    Thread.sleep(800);
                }
            } catch(Exception ex) {
                if (isCurrent(token)) {
                    clearValues();
                    updateStatus("● Нет связи с ЭБУ",0xffff8d8d);
                    final String msg=ex.getClass().getSimpleName()+": "+ex.getMessage();
                    appendDiagnostic("ОШИБКА: "+msg);
                    runOnUiThread(() -> { if (isCurrent(token)) details.setText("Ошибка подключения/чтения: "+msg); });
                }
            } finally {
                c.close();
                if (link==c) link=null;
                if (generation.get()==token) {
                    running=false;
                    runOnUiThread(() -> { if(generation.get()==token) {connect.setEnabled(true);disconnect.setEnabled(false);readCodes.setEnabled(false);} });
                }
            }
        });
    }
    private boolean isCurrent(int token) { return running && generation.get()==token; }
    private void appendDiagnostic(String message) {
        String timestamp=new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date());
        String snapshot;
        synchronized(diagnosticLog) {
            diagnosticLog.append(timestamp).append("  ").append(message).append('\n');
            if (diagnosticLog.length()>14000) diagnosticLog.delete(0,diagnosticLog.length()-10000);
            snapshot=diagnosticLog.toString();
        }
        runOnUiThread(() -> { if (diagnosticView!=null) diagnosticView.setText(snapshot); });
    }
    private void shareDiagnostics() {
        String content;
        synchronized(diagnosticLog) {content=diagnosticLog.toString();}
        if (content.isEmpty()) content="Журнал пуст";
        Intent intent=new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT,"Vesta AI 1.7.2 — диагностика подключения");
        intent.putExtra(Intent.EXTRA_TEXT,content);
        startActivity(Intent.createChooser(intent,"Поделиться журналом"));
    }
    private static String safeShort(String response) {
        if (response == null) return "null";
        String clean = response.replace('\r', ' ').replace('\n', ' ').trim();
        return clean.length() > 90 ? clean.substring(0, 90) : clean;
    }
    private void stopConnection() {
        generation.incrementAndGet();
        running=false;
        dtcRequested.set(false);
        scanRequested.set(false); scanExtended.set(false);
        ElmConnection c=link;
        if(c!=null)c.close();
        clearValues(); updateStatus("● Не подключено",0xffffb86b);
        if(connect!=null)connect.setEnabled(true);
        if(disconnect!=null)disconnect.setEnabled(false);
        if(readCodes!=null)readCodes.setEnabled(false);
    }
    private void requestEngineCodes() {
        if (!running || link == null) {
            new AlertDialog.Builder(this).setMessage("Сначала подключитесь к ЭБУ двигателя.").setPositiveButton("OK",null).show();
            return;
        }
        if (dtcRequested.compareAndSet(false,true)) {
            appendDiagnostic("Пользователь запросил Mode 03 (ошибки двигателя)");
            readCodes.setEnabled(false);
        }
    }
    private void readEngineCodes(ElmConnection c, int token) throws Exception {
        appendDiagnostic("Mode 03: читаем только сохранённые DTC двигателя");
        String raw;
        try { raw=c.command("03", 6000); }
        catch(Exception ex) {
            if (isCurrent(token)) {
                appendDiagnostic("Ошибка Mode 03: "+ex.getMessage());
                runOnUiThread(() -> {
                    if (!isCurrent(token)) return;
                    readCodes.setEnabled(true);
                    engineSummary.setText("Последняя попытка: нет ответа · состояние неизвестно");
                    new AlertDialog.Builder(this).setTitle("Не удалось прочитать DTC двигателя")
                            .setMessage("Ответ не получен: "+ex.getMessage()+"\nСостояние ошибок неизвестно.")
                            .setPositiveButton("Закрыть",null).show();
                });
            }
            return;
        }
        if (!isCurrent(token)) return;
        String cleaned=raw.replace('\r',' ').replace('\n',' ').trim();
        EngineDtcDecoder.Result decoded=EngineDtcDecoder.decode(raw);
        boolean valid=decoded.state!=EngineDtcDecoder.State.UNKNOWN;
        final String result=decoded.label()+"\n"+decoded.details+"\n\nRAW: "+cleaned+"\nТолько сохранённые ошибки двигателя (Mode 03); ABS, SRS, AMT, ГБО и другие режимы не проверены.";
        appendDiagnostic("Mode 03: "+decoded.state.name());
        if(valid) {
            lastDtcRaw=cleaned; lastDtcAt=System.currentTimeMillis();
            long timestamp=System.currentTimeMillis();
            storageWorker.execute(() -> {
                try { database.addEngineDtcRaw(timestamp,cleaned); }
                catch(Exception ex) { appendDiagnostic("Ошибка записи Mode 03: "+ex.getMessage()); }
            });
        }
        runOnUiThread(() -> {
            if (!isCurrent(token)) return;
            readCodes.setEnabled(true);
            engineSummary.setText("Последний ответ Mode 03: "+decoded.label());
            new AlertDialog.Builder(this).setTitle("DTC двигателя — Mode 03")
                 .setMessage(result).setPositiveButton("Закрыть",null).show();
        });
    }
    private void showCodeHistory() {
        storageWorker.execute(() -> {
            try {
                String report=database.latestEngineDtc(20);
                runOnUiThread(() -> { if(!isFinishing() && !isDestroyed())
                    new AlertDialog.Builder(this).setTitle("История ответов двигателя")
                    .setMessage(report).setPositiveButton("Закрыть",null).show(); });
            } catch(Exception ex) { showDatabaseError(ex); }
        });
    }
    private void showHistory() {
        storageWorker.execute(() -> {
            try {
                String rows=database.latest(30);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) new AlertDialog.Builder(this)
                        .setTitle("Последние 30 измерений").setMessage(rows)
                        .setPositiveButton("Закрыть",null).show();
                });
            } catch (Exception e) { showDatabaseError(e); }
        });
    }
    private void exportCsv() {
        storageWorker.execute(() -> {
            try {
                String csv=database.csv(300);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Intent share=new Intent(Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(Intent.EXTRA_SUBJECT,"Vesta AI — журнал OBD");
                    share.putExtra(Intent.EXTRA_TEXT,csv);
                    startActivity(Intent.createChooser(share,"Поделиться журналом"));
                });
            } catch (Exception e) { showDatabaseError(e); }
        });
    }
    private void showDatabaseError(Exception e) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) new AlertDialog.Builder(this)
                .setMessage("Ошибка локальной истории: " + e.getMessage())
                .setPositiveButton("OK",null).show();
        });
    }
    // Android's built-in voice interfaces: no OpenAI API, no vehicle control commands.
    private void initializeVoice() {
        final int attempt=++voiceGeneration;
        ttsReady=false;
        if(tts!=null){tts.stop();tts.shutdown();tts=null;}
        final boolean ru=voicePrefs().getBoolean("ruvoice",true);
        voiceInfo("Подключение: "+(ru?"RuVoice / Silero":"системный TTS"));
        if(ru && getPackageManager().queryIntentServices(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(RUVOICE),0).isEmpty()){
            voiceInfo("RuVoice не обнаружен. Установи движок или выбери системный TTS вручную.");return;
        }
        TextToSpeech.OnInitListener listener=result->handler.post(()->{
            if(attempt!=voiceGeneration||isFinishing()||isDestroyed())return;
            if(result!=TextToSpeech.SUCCESS||tts==null){voiceInfo("Ошибка запуска TTS: "+result);return;}
            try{
                int lang=tts.setLanguage(new Locale("ru","RU"));
                if(lang<0){voiceInfo("Русский голос недоступен: "+lang+". Проверь голосовой пакет RuVoice.");return;}
                java.util.List<android.speech.tts.Voice> voices=russianVoices();
                String wanted=voicePrefs().getString("speaker","");
                android.speech.tts.Voice selected=null;
                for(android.speech.tts.Voice v:voices)if(v.getName().equals(wanted))selected=v;
                if(ru && voices.stream().noneMatch(v->looksLikeSilero(v.getName()))){voiceInfo("RuVoice запрошен, но голоса Silero не обнаружены. Возможен автоматический переход Android на другой движок. Проверь пакет голосов.");return;}
                if(ru && (selected==null||!looksLikeSilero(selected.getName()))){
                    android.speech.tts.Voice current=tts.getVoice();
                    if(current!=null&&looksLikeSilero(current.getName())&&voices.contains(current))selected=current;
                    else for(android.speech.tts.Voice v:voices)if(looksLikeSilero(v.getName())){selected=v;break;}
                }
                if(selected!=null&&tts.setVoice(selected)!=TextToSpeech.SUCCESS){voiceInfo("Не удалось выбрать голос: "+selected.getName());return;}
                tts.setSpeechRate(voicePrefs().getFloat("rate",0.95f));tts.setPitch(voicePrefs().getFloat("pitch",1f));
                tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                    public void onStart(String id){handler.post(()->{if(attempt==voiceGeneration)stopWake();});}
                    public void onDone(String id){handler.post(()->{if(attempt==voiceGeneration){if("vesta-voice-test".equals(id))voiceInfo("Тест озвучки завершён · "+activeVoice());scheduleWake(1000);}});}
                    public void onError(String id){onError(id,TextToSpeech.ERROR);}
                    public void onError(String id,int code){handler.post(()->{if(attempt==voiceGeneration){voiceInfo("Ошибка синтеза: "+code+" · "+activeVoice());voiceStatus.setText("Ошибка озвучки: "+code+". Настройки → Голос Весты");scheduleWake(1500);}});}
                });
                ttsReady=true;voiceInfo("Голос готов · "+activeVoice());
            }catch(Exception e){voiceInfo("Ошибка настройки голоса: "+e.getClass().getSimpleName());}
        });
        tts=ru?new TextToSpeech(getApplicationContext(),listener,RUVOICE):new TextToSpeech(getApplicationContext(),listener);
    }
    private static boolean looksLikeSilero(String name){
        String n=name.toLowerCase(Locale.ROOT);
        return n.contains("silero")||n.contains("xenia")||n.contains("kseniya")||n.contains("baya")||n.contains("aidar")||n.contains("eugene");
    }
    private String activeVoice(){android.speech.tts.Voice v=tts==null?null:tts.getVoice();return (voicePrefs().getBoolean("ruvoice",true)?"Запрошен RuVoice":"Системный TTS")+" · "+(v==null?"голос неизвестен":v.getName());}
    private java.util.List<android.speech.tts.Voice> russianVoices(){
        java.util.List<android.speech.tts.Voice> result=new ArrayList<>();
        if(tts!=null){Set<android.speech.tts.Voice> all=tts.getVoices();if(all!=null)for(android.speech.tts.Voice v:all)if("ru".equals(v.getLocale().getLanguage()))result.add(v);}
        result.sort(java.util.Comparator.comparing(android.speech.tts.Voice::getName));return result;
    }
    private void testVoice(){
        if(!ttsReady||tts==null){new AlertDialog.Builder(this).setTitle("Голос не готов").setMessage(voiceEngineStatus.getText()).setPositiveButton("OK",null).show();return;}
        stopWake();voiceInfo("Проверка · "+activeVoice());
        if(tts.speak("Привет! Я твоя Веста. Ну что, куда сегодня поедем?",TextToSpeech.QUEUE_FLUSH,null,"vesta-voice-test")!=TextToSpeech.SUCCESS)voiceInfo("Не удалось начать синтез · "+activeVoice());
    }
    private void showVoiceSettings(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(18),dp(8),dp(18),dp(8));
        android.widget.RadioGroup engines=new android.widget.RadioGroup(this);
        android.widget.RadioButton silero=new android.widget.RadioButton(this),system=new android.widget.RadioButton(this);
        silero.setId(View.generateViewId());system.setId(View.generateViewId());silero.setText("RuVoice / Silero");system.setText("Системный TTS (резервный)");engines.addView(silero);engines.addView(system);engines.check(voicePrefs().getBoolean("ruvoice",true)?silero.getId():system.getId());panel.addView(engines);
        label(panel,"Смена движка: сохрани, затем открой настройки снова для выбора голоса.",12,MUTED);
        java.util.List<android.speech.tts.Voice> voices=ttsReady?russianVoices():new ArrayList<>();
        ArrayList<String> names=new ArrayList<>();names.add("По умолчанию в движке");for(android.speech.tts.Voice v:voices)names.add(v.getName());
        android.widget.Spinner picker=new android.widget.Spinner(this);android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names);picker.setAdapter(adapter);picker.setSelection(Math.max(0,names.indexOf(voicePrefs().getString("speaker",""))));panel.addView(picker);
        label(panel,"Скорость речи · 0,7–1,3",13,MUTED);android.widget.SeekBar rate=new android.widget.SeekBar(this);rate.setMax(12);rate.setProgress(Math.round((voicePrefs().getFloat("rate",.95f)-.7f)*20));panel.addView(rate);
        label(panel,"Высота голоса · 0,8–1,2",13,MUTED);android.widget.SeekBar pitch=new android.widget.SeekBar(this);pitch.setMax(8);pitch.setProgress(Math.round((voicePrefs().getFloat("pitch",1f)-.8f)*20));panel.addView(pitch);
        new AlertDialog.Builder(this).setTitle("Голос Весты").setView(panel).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            boolean ru=engines.getCheckedRadioButtonId()==silero.getId();boolean same=ru==voicePrefs().getBoolean("ruvoice",true);int index=picker.getSelectedItemPosition();
            voicePrefs().edit().putBoolean("ruvoice",ru).putString("speaker",same&&index>0?names.get(index):"").putFloat("rate",.7f+rate.getProgress()*.05f).putFloat("pitch",.8f+pitch.getProgress()*.05f).apply();initializeVoice();
        }).show();
    }
    private void startVoiceRecognition() {
        if(aiBusy)return;
        stopWake();
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Задайте любой вопрос Весте");
        try {
            voiceStatus.setText("Слушаю вопрос…");
            startActivityForResult(intent, REQUEST_VOICE);
        } catch (android.content.ActivityNotFoundException ex) {
            voiceStatus.setText("На телефоне нет приложения распознавания речи.");
            new AlertDialog.Builder(this).setMessage("Установите или включите системный сервис распознавания речи (например, Google Speech Services).")
                    .setPositiveButton("OK",null).show();
        }
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode == REQUEST_AI_VOICE){
            if(resultCode==RESULT_OK&&data!=null){ArrayList<String> phrases=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if(phrases!=null&&!phrases.isEmpty())askCloud(phrases.get(0));}
            return;
        }
        if (requestCode != REQUEST_VOICE) return;
        if (resultCode != RESULT_OK || data == null) {
            voiceStatus.setText("Распознавание отменено или речь не распознана.");
            return;
        }
        ArrayList<String> phrases = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (phrases == null || phrases.isEmpty() || phrases.get(0)==null) {
            voiceStatus.setText("Не удалось распознать вопрос.");
            return;
        }
        askCloud(phrases.get(0));
    }
    private void showAnswer(String q, String answer, String mode) {
        stopWake();
        if(chatLog!=null){LinearLayout pair=card(chatLog);label(pair,"ВЫ",11,ACCENT);label(pair,DialogueMemory.redact(q),15,Color.WHITE);spacer(pair,8);label(pair,"ВЕСТА · "+mode,11,ACCENT);label(pair,DialogueMemory.redact(answer),15,Color.WHITE);while(chatLog.getChildCount()>9)chatLog.removeViewAt(1);homeConversation.setText("Последний разговор\n"+DialogueMemory.redact(q));}
        voiceStatus.setText("Ответ получен · " + mode);
        if(currentPage==1) screens[1].post(()->screens[1].smoothScrollTo(0,chatLog.getTop()));
        if(ttsReady && tts!=null) { if(tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"vesta-answer")!=TextToSpeech.SUCCESS) voiceStatus.setText("Ответ получен · ошибка запуска озвучки. Проверь Голос Весты в настройках."); }
        else {voiceStatus.setText("Ответ получен · голос не готов. "+voiceEngineStatus.getText());scheduleWake(1200); }
    }
    private void configureGiga() {
        disableWake();
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(18),dp(8),dp(18),0);
        EditText key=new EditText(this);key.setSingleLine(true);key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setHint("Новый Authorization Key (Base64)");form.addView(key);
        android.widget.Spinner models=new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_item,GigaChatClient.MODELS);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);models.setAdapter(adapter);form.addView(models);
        android.widget.CheckBox free=new android.widget.CheckBox(this);free.setText("Подтверждаю: личный Freemium, без платных пакетов");form.addView(free);
        android.widget.CheckBox save=new android.widget.CheckBox(this);save.setText("Сохранить ключ на этом телефоне (Android Keystore)");form.addView(save);
        GigaChatClient current=giga;
        String state=current==null?"Не подключено":current.model()+" · токенов по ответам за сеанс: "+current.used()+(current.exhausted()?" · лимит исчерпан":"");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("GigaChat · "+state)
        .setMessage("Ключ можно сохранить в зашифрованном виде. Проверка отправит один короткий запрос без текущей телеметрии. Используй только личный Freemium. Корневой сертификат GigaChat включается при сборке APK.")
        .setView(form).setNegativeButton("Отмена",null).setNeutralButton("Отключить",(d,w)->{giga=null;secure.remove("giga");gatewayUrl="";gatewayToken="";conversation.clear();gigaStatus.setText("GigaChat: отключён");})
        .setPositiveButton("Подключить и проверить",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String k=key.getText().toString().replaceAll("\\s+","");
            if(!free.isChecked()){free.setError("Подтверди бесплатный режим");return;}
            if(!GigaChatClient.validKey(k)){key.setError("Нужен полный Authorization Key (Base64)");return;}
            final GigaChatClient candidate=new GigaChatClient(k,models.getSelectedItem().toString());
            giga=null;gatewayUrl="";gatewayToken="";conversation.clear();setAiEnabled(false);
            dialog.setCancelable(false);dialog.getButton(-1).setEnabled(false);dialog.getButton(-2).setEnabled(false);dialog.getButton(-3).setEnabled(false);
            gigaStatus.setText("GigaChat: проверяю авторизацию…");dialog.setTitle("GigaChat: подключение…");
            aiWorker.execute(()->{
                String message;boolean ok=false;String stage="OAuth";
                try{candidate.check();stage="Генерация";candidate.ask("Ответь одним словом: привет",new OfflineVestaAdvisor.Context(null,null,null,0,System.currentTimeMillis()),"","");ok=true;message="Авторизация и генерация успешны.";}
                catch(Exception ex){message=stage+": "+gigaError(ex);}
                final boolean success=ok;final String text=message;
                runOnUiThread(()->{if(isFinishing()||isDestroyed())return;setAiEnabled(true);gigaStatus.setText("GigaChat: "+text);voiceStatus.setText(text);
                    if(success){giga=candidate;try{if(save.isChecked())secure.put("giga",candidate.model()+"\n"+k);else secure.remove("giga");}catch(Exception err){gigaStatus.setText("GigaChat подключён; ключ не сохранён");}key.setText("");dialog.dismiss();new AlertDialog.Builder(this).setTitle("GigaChat подключён").setMessage(text).setPositiveButton("OK",null).show();}
                    else{dialog.setTitle("Ошибка GigaChat");dialog.setMessage(text);dialog.setCancelable(true);dialog.getButton(-1).setEnabled(true);dialog.getButton(-2).setEnabled(true);dialog.getButton(-3).setEnabled(true);}
                });
            });
        });
    }
    private String gigaError(Exception ex){
        if(ex instanceof GigaChatClient.ApiError){int code=((GigaChatClient.ApiError)ex).status;
            if(code==402)return "Лимит модели исчерпан. Автономный режим; покупки не выполняются.";
            if(code==401||code==403)return "Ошибка авторизации. Проверь ключ и доступ к модели.";
            if(code==429)return "Сервис занят. Попробуй позже.";
            return "Ошибка API HTTP "+code;
        }
        if(ex instanceof javax.net.ssl.SSLException){
            StringBuilder detail=new StringBuilder("TLS 1.2.3: ");
            Throwable cause=ex;
            for(int i=0;cause!=null && i<6;i++,cause=cause.getCause()){
                if(i>0)detail.append("\nПричина: ");
                detail.append(cause.getClass().getSimpleName());
                String msg=cause.getMessage();
                if(msg!=null){
                    msg=msg.replaceAll("(?i)(Basic|Bearer)\\s+[^\\s]+","$1 [скрыто]").replaceAll("[A-Za-z0-9+/=_-]{40,}","[скрыто]");
                    detail.append(": ").append(msg.substring(0,Math.min(240,msg.length())));
                }
                if(cause.getCause()==cause)break;
            }
            detail.append("\nПроверка сертификатов включена.");
            return detail.toString();
        }
        if(ex instanceof java.net.UnknownHostException)return "DNS: сервер не найден. Проверь интернет и DNS.";
        if(ex instanceof java.net.SocketTimeoutException)return "Тайм-аут сети. Проверь доступ к API и порту 9443.";
        if(ex instanceof java.net.ConnectException)return "Не удалось открыть соединение. Проверь сеть и порт 9443.";
        if(ex instanceof org.json.JSONException)return "Некорректный формат JSON ответа API.";
        return "Ошибка соединения: "+ex.getClass().getSimpleName();
    }
    private void setAiEnabled(boolean enabled){aiBusy=!enabled;speakButton.setEnabled(enabled);askDeepSeek.setEnabled(enabled);voiceDeepSeek.setEnabled(enabled);gatewaySettings.setEnabled(enabled);gigaSettings.setEnabled(enabled);}
    private void configureGateway() {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(18),dp(8),dp(18),0);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://ваш-worker.workers.dev");
        url.setText(gatewayUrl);
        form.addView(url);
        EditText token = new EditText(this);
        token.setHint("Токен доступа к шлюзу (не ключ DeepSeek)");
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(token);
        new AlertDialog.Builder(this).setTitle("Защищённый шлюз DeepSeek")
            .setMessage("Вводи только HTTPS-адрес своего шлюза. Ключ DeepSeek хранится на сервере, НЕ здесь. Токен сохраняется только в памяти процесса. Включение разрешает отправку обычных вопросов, ограниченной телеметрии, справки и последних реплик в облако. Не вводи личные данные.")
            .setView(form).setNegativeButton("Отмена",null)
            .setNeutralButton("Отключить",(d,w)->{giga=null;secure.remove("giga");gatewayUrl="";gatewayToken="";conversation.clear();voiceStatus.setText("Облачный ИИ отключён.");})
            .setPositiveButton("Сохранить",(d,w)->{
                String u=url.getText().toString().trim();
                String t=token.getText().toString().trim();
                if(!DeepSeekGatewayClient.validHttpsUrl(u) || t.length()<16){
                    new AlertDialog.Builder(this).setMessage("Нужен HTTPS-адрес своего шлюза и токен длиной минимум 16 символов.").setPositiveButton("OK",null).show();return;
                }
                giga=null; secure.remove("giga"); gigaStatus.setText("GigaChat: отключён (выбран шлюз)"); gatewayUrl=u; gatewayToken=t; conversation.clear();
                voiceStatus.setText("Шлюз настроен. Гибридный диалог включён.");
            }).show();
    }
    private void askKnowledgeDialog() {
        if (knowledge == null) {
            new AlertDialog.Builder(this).setMessage("Локальная база знаний не загрузилась. Проверь файл assets/vesta_knowledge_v1.json.").setPositiveButton("OK",null).show();
            return;
        }
        EditText field=new EditText(this);
        field.setHint("Например: сколько масла заливать в 21129?");
        new AlertDialog.Builder(this).setTitle("Справочник Vesta AI")
            .setView(field).setNegativeButton("Отмена",null)
            .setPositiveButton("Найти",(d,w)->{
                String answer=knowledge.search(field.getText().toString(),2);
                new AlertDialog.Builder(this).setTitle("Документация Весты")
                    .setMessage(answer).setPositiveButton("Закрыть",null)
                    .setNeutralButton("Озвучить",(d2,w2)->{
                        if(ttsReady&&tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"vesta-knowledge");
                    }).show();
            }).show();
    }
    private void askDeepSeekDialog() {
        EditText field = new EditText(this);
        field.setHint("Например: что проверить при P0327?");
        field.setMinLines(2);
        new AlertDialog.Builder(this).setTitle("Разговор с Вестой")
            .setView(field).setNegativeButton("Отмена",null)
            .setPositiveButton("Отправить",(d,w)->askCloud(field.getText().toString())).show();
    }
    private void startDeepSeekVoice() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT,"Вопрос к DeepSeek (платный запрос)");
        try { startActivityForResult(intent, REQUEST_AI_VOICE); }
        catch(android.content.ActivityNotFoundException ex){voiceStatus.setText("Распознавание речи недоступно. Используй текстовый ввод.");}
    }
    private void askCloud(String question) {
        if(question==null || question.trim().isEmpty())return;
        final String q=question.trim();
        final boolean includeCan=shareCan;shareCan=false;
        if(aiBusy)return;
        if(q.length()>1200){showAnswer(q,"Сократи вопрос до 1200 символов.","локально");return;}
        if(DialogueMemory.serviceQuestion(q)) {
            storageWorker.execute(()->{
                String result;
                try { result=database.recentService(8); }
                catch(Exception e){result="Не удалось прочитать журнал обслуживания.";}
                final String text=result;
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())showAnswer(q,text,"журнал");});
            }); return;
        }
        if(includeCan && giga==null && (!DeepSeekGatewayClient.validHttpsUrl(gatewayUrl)||gatewayToken.isEmpty())){showAnswer(q,"Облако не подключено. Отчёт доступен локально.","офлайн");return;}
        String direct=DialogueMemory.directFact(q,contextSnapshot());
        if(direct!=null){showAnswer(q,direct,"локально");return;}
        final GigaChatClient personal=giga;
        if(personal!=null && personal.exhausted()){showAnswer(q,"Бесплатный лимит модели исчерпан. "+answerVoice(q),"офлайн");return;}
        if(personal==null && (!DeepSeekGatewayClient.validHttpsUrl(gatewayUrl)||gatewayToken.isEmpty())){
            showAnswer(q,answerVoice(q),"офлайн");return;
        }
        final String u=gatewayUrl, token=gatewayToken;
        final String previous=conversation.context();
        final String recalled=rememberConversation?conversation.recall(q):"";
        final String can=includeCan?scanReport.replaceAll("(?m) \\| RAW: [^\r\n]*", "").replaceAll("(?m)Положительный ответ: [0-9A-F]+", "Положительный ответ (идентификатор скрыт)"):"";
        setAiEnabled(false);
        voiceStatus.setText("Веста обдумывает вопрос…");
        aiWorker.execute(()->{
            String answer; boolean success=false;
            try {
                String excerpt=knowledge==null?"":knowledge.cloudExcerpt(q+" "+conversation.lastQuestion(),2400);
                if(!recalled.isEmpty())excerpt+="\nИсторические реплики (не факты о текущем состоянии): "+recalled;
                if(!can.isEmpty())excerpt+="\nИсторический профильный CAN отчёт (не текущие данные, блоки не идентифицированы): "+can;
                answer=personal!=null?personal.ask(DialogueMemory.redact(q),contextSnapshot(),DialogueMemory.redact(excerpt),previous):DeepSeekGatewayClient.ask(u,token,DialogueMemory.redact(q),contextSnapshot(),DialogueMemory.redact(excerpt),previous);
                success=true;
            } catch(Exception ex){answer=(personal!=null?gigaError(ex):"Облако недоступно.")+" "+answerVoice(q);}
            final String result=answer; final boolean online=success;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                setAiEnabled(true);
                if(online){conversation.add(q,result);if(rememberConversation)try{secure.put("memory",conversation.archive());}catch(Exception e){voiceStatus.setText("Не удалось сохранить память");}}
                if(personal!=null)gigaStatus.setText(online?"GigaChat: ответ получен · токенов за сеанс "+personal.used():"GigaChat: запрос не выполнен (см. ответ)");
                showAnswer(q,result,online?(personal!=null?personal.model()+" · за сеанс "+personal.used()+" токенов":"ИИ"):"офлайн");
            });
        });
    }
    private OfflineVestaAdvisor.Context contextSnapshot() {
        boolean fresh=running && link!=null && lastFactAt>0 &&
                System.currentTimeMillis()>=lastFactAt && System.currentTimeMillis()-lastFactAt<=MAX_VOICE_FACT_AGE_MS;
        return new OfflineVestaAdvisor.Context(fresh?lastRpmValue:null,
                fresh?lastTempValue:null,lastDtcRaw,
                lastDtcAt, System.currentTimeMillis());
    }
    private void showCarProfile() {
        String info=knowledge==null?"База знаний не загружена. Проверь assets/vesta_knowledge_v1.json.":knowledge.catalogue();
        new AlertDialog.Builder(this).setTitle("🚗 Я — LADA Vesta SW")
                .setMessage(info).setPositiveButton("Закрыть",null)
                .setNeutralButton("Озвучить",(d,w)->{if(ttsReady&&tts!=null)tts.speak(
                    knowledge==null?info:knowledge.identity(),TextToSpeech.QUEUE_FLUSH,null,"vesta-identity");}).show();
    }
    private String answerVoice(String utterance) {
        if (utterance == null) utterance = "";
        String q=utterance.toLowerCase(java.util.Locale.ROOT).replace('ё','е');
        // Identity has priority over generic "двигатель" telemetry matching.
        if (knowledge != null && (q.contains("кто ты") || q.contains("что ты за машин") ||
            q.contains("какая ты машин") || q.contains("расскажи о себе") ||
            q.contains("какая у меня машин") || q.contains("мой автомобиль") ||
            q.contains("моя комплектация") || q.contains("какая у тебя комплектация"))) return knowledge.identity();
        // Dynamic questions are always answered from freshness-gated telemetry.
        if (q.contains("давлен") && (q.contains("масл")||q.contains("ламп")))return OfflineVestaAdvisor.answer(utterance,contextSnapshot());
        if (q.contains("какая сейчас температур") || q.contains("температура сейчас") ||
            q.contains("температура двигател") || q.contains("сколько градусов сейчас") ||
            q.contains("температура охлажд"))return OfflineVestaAdvisor.answer("температура",contextSnapshot());
        if (q.contains("какие сейчас оборот") || q.contains("сколько оборот") ||
            q.contains("обороты сейчас") || q.equals("обороты"))return OfflineVestaAdvisor.answer("обороты",contextSnapshot());
        if (q.contains("какие ошибки") || q.contains("есть ошибки") ||
            q.contains("прочитай ошибки") || q.contains("ошибки сейчас"))return OfflineVestaAdvisor.answer("ошибки",contextSnapshot());
        String casual=DialogueMemory.casual(q);
        if(casual!=null)return casual;
        if (q.contains("как себя чувству")||q.contains("как дела")||q.contains("твое состояние")||
            q.contains("оцени состояни"))return OfflineVestaAdvisor.assessment(contextSnapshot());
        if (q.contains("привет")||q.contains("здравств"))return "Привет! Я твоя Лада Веста SW с мотором 21129 и роботом АМТ. Знаю свой справочник и слежу за доступными показаниями двигателя.";
        // Any vehicle topic may use the local library.
        if (knowledge != null && knowledge.hasMatch(utterance))return knowledge.search(utterance,1);
        return OfflineVestaAdvisor.answer(utterance,contextSnapshot());
    }
    private void showHealth() {
        String assessment=OfflineVestaAdvisor.assessment(contextSnapshot());
        new AlertDialog.Builder(this).setTitle("Vesta AI · оценка доступных данных")
            .setMessage(assessment).setPositiveButton("Закрыть",null).show();
    }
    private void showMaintenance() {
        storageWorker.execute(()->{
            try{String result=database.recentService(30);runOnUiThread(()->{
                if(!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this)
                    .setTitle("Журнал обслуживания").setMessage(result)
                    .setPositiveButton("Закрыть",null).show();
            });}catch(Exception ex){showDatabaseError(ex);}
        });
    }
    private void addMaintenanceDialog(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(6),dp(20),0);
        EditText title=new EditText(this);title.setHint("Работа: замена масла, фильтр…");form.addView(title);
        EditText odo=new EditText(this);odo.setHint("Пробег, км (необязательно)");
        odo.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);form.addView(odo);
        EditText note=new EditText(this);note.setHint("Примечание (необязательно)");form.addView(note);
        new AlertDialog.Builder(this).setTitle("Запись обслуживания").setView(form)
            .setNegativeButton("Отмена",null)
            .setPositiveButton("Сохранить",(dlg,w)->{
                final String task=title.getText().toString().trim();
                if(task.isEmpty()){new AlertDialog.Builder(this).setMessage("Не указана работа — запись не создана.").setPositiveButton("OK",null).show();return;}
                final String comment=note.getText().toString();
                final String mileage=odo.getText().toString().trim();
                Long km=null;
                try{if(!mileage.isEmpty())km=Long.parseLong(mileage);}catch(NumberFormatException ex){
                    new AlertDialog.Builder(this).setMessage("Некорректный пробег. Запись не сохранена.").setPositiveButton("OK",null).show();return;
                }
                final Long finalKm=km;
                storageWorker.execute(()->{
                    try{database.addService(System.currentTimeMillis(),task,comment,finalKm);
                        runOnUiThread(()->{voiceStatus.setText("Сохранено обслуживание: "+task);refreshService();});
                    }catch(Exception ex){showDatabaseError(ex);}
                });
            }).show();
    }
    private void restorePrivate(){
        try{String saved=secure.get("memory");rememberConversation="yes".equals(secure.get("memory_enabled"));if(rememberConversation)conversation.restore(saved);String g=secure.get("giga");if(!g.isEmpty()){String[] a=g.split("\n",2);if(a.length==2&&GigaChatClient.validKey(a[1])&&java.util.Arrays.asList(GigaChatClient.MODELS).contains(a[0])){GigaChatClient candidate=new GigaChatClient(a[1],a[0]);setAiEnabled(false);gigaStatus.setText("GigaChat: проверка сохранённого ключа…");aiWorker.execute(()->{String error=null;try{candidate.check();}catch(Exception e){error=gigaError(e);}final String msg=error;runOnUiThread(()->{if(isDestroyed()||isFinishing())return;setAiEnabled(true);if(msg==null){giga=candidate;gigaStatus.setText("GigaChat: авторизация восстановлена");}else gigaStatus.setText("GigaChat: "+msg);});});}}}catch(Exception e){gigaStatus.setText("Не удалось открыть защищённое хранилище; введи ключ заново");}
    }
    private void memorySettings(){if(aiBusy)return;disableWake();new AlertDialog.Builder(this).setTitle("Локальная память").setMessage("До 60 сокращённых облачных пар реплик, шифрование Android Keystore. Старые записи можно посмотреть здесь; при включении памяти в облако также могут передаваться до двух подходящих старых реплик. Не вводи секреты в разговор.\n\n"+conversation.archive().replace('\u001e','\n')).setNeutralButton("Удалить всё",(d,w)->{conversation.erase();secure.remove("memory");secure.remove("memory_enabled");rememberConversation=false;if(chatLog!=null){chatLog.removeAllViews();label(chatLog,"Разговор",16,Color.WHITE);}if(homeConversation!=null)homeConversation.setText("Последний разговор: пока нет");}).setNegativeButton("Закрыть",null).setPositiveButton(rememberConversation?"Не сохранять далее":"Сохранять историю",(d,w)->{rememberConversation=!rememberConversation;if(!rememberConversation){secure.remove("memory");secure.remove("memory_enabled");}else try{secure.put("memory",conversation.archive());secure.put("memory_enabled","yes");}catch(Exception e){rememberConversation=false;}}).show();}
    private void checkTemperature(Double value){long now=android.os.SystemClock.elapsedRealtime();if(now-lastHotSample>10000)hotCount=0;lastHotSample=now;if(!alerts||value==null){hotCount=0;return;}if(value>=115){hotCount++;if(hotCount>=3&&!hotWarned){hotWarned=true;disableWake();String msg="Высокая температура охлаждающей жидкости по трём замерам. Безопасно остановись и проверь состояние двигателя. Это предупредительный порог, не заводская норма.";voiceStatus.setText(msg);if(ttsReady&&tts!=null)tts.speak(msg,TextToSpeech.QUEUE_FLUSH,null,"vesta-warning");}}else{hotCount=0;if(value<105)hotWarned=false;}}
    private void toggleWake(){if(wakeEnabled){disableWake();return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},121);voiceStatus.setText("Разреши микрофон, затем включи режим снова.");return;}if(!android.speech.SpeechRecognizer.isRecognitionAvailable(this)){voiceStatus.setText("Сервис распознавания недоступен");return;}new AlertDialog.Builder(this).setMessage("Режим слушает микрофон только при открытом экране приложения. Сервис Android может отправлять речь в сеть. Используй на стоянке; скажи Веста и вопрос одной фразой.").setNegativeButton("Нет",null).setPositiveButton("Включить",(d,w)->{wakeEnabled=true;voiceLoopButton.setText("Голосовая активация: включена");scheduleWake(300);}).show();}
    private void disableWake(){wakeEnabled=false;stopWake();if(voiceLoopButton!=null)voiceLoopButton.setText("Голосовая активация (экран открыт): выключена");}
    private void stopWake(){if(wake!=null){android.speech.SpeechRecognizer old=wake;wake=null;old.cancel();old.destroy();}}
    private final Runnable wakeTask=()->listenWake();
    private void scheduleWake(long delay){handler.removeCallbacks(wakeTask);if(wakeEnabled&&foreground)handler.postDelayed(wakeTask,delay);}
    private void listenWake(){if(!wakeEnabled||!foreground||isFinishing()||isDestroyed())return;if(aiBusy||(tts!=null&&tts.isSpeaking())){scheduleWake(1500);return;}if(wake!=null)return;try{final android.speech.SpeechRecognizer rec=android.speech.SpeechRecognizer.createSpeechRecognizer(this);wake=rec;rec.setRecognitionListener(new android.speech.RecognitionListener(){public void onReadyForSpeech(Bundle b){}public void onBeginningOfSpeech(){}public void onRmsChanged(float f){}public void onBufferReceived(byte[] b){}public void onEndOfSpeech(){}public void onPartialResults(Bundle b){}public void onEvent(int i,Bundle b){}public void onError(int i){if(wake!=rec)return;stopWake();if(i==9||i==5){disableWake();voiceStatus.setText("Голосовой режим остановлен: "+i);}else scheduleWake(2500);}public void onResults(Bundle b){if(wake!=rec)return;ArrayList<String> a=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);stopWake();if(a!=null&&!a.isEmpty()){String q=a.get(0).trim();if(q.toLowerCase(Locale.ROOT).matches("^веста[ ,.!?].+")){askCloud(q.substring(5).replaceFirst("^[ ,.!?]+",""));scheduleWake(2000);return;}}scheduleWake(1200);}});Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");rec.startListening(i);}catch(Exception e){disableWake();voiceStatus.setText("Голосовой режим недоступен");}}
    @Override protected void onResume(){super.onResume();foreground=true;getWindow().getDecorView().invalidate();handler.removeCallbacks(dashboardTick);handler.post(dashboardTick);}
    @Override protected void onPause(){foreground=false;handler.removeCallbacks(dashboardTick);disableWake();super.onPause();}
    @Override protected void onDestroy() { stopWake();handler.removeCallbacksAndMessages(null);stopConnection(); if(tts!=null){tts.stop();tts.shutdown();} worker.shutdownNow(); storageWorker.shutdown(); aiWorker.shutdownNow(); super.onDestroy(); }
}
