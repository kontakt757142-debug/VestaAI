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
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(15,19,28));
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(24), dp(30), dp(24), dp(24));
        scroll.addView(body);
        label(body,"VESTA AI",29,Color.WHITE);
        label(body,"Версия 1.3.0 · техсправочник 128 карточек · Vesta SW 21129",12,0xff8090a4);
        label(body,"Я — LADA Vesta SW · ВАЗ-21129 · AMT · LPG STAG-200",13,0xffaab4c4);
        Button carButton = button(body,"🚗 Обо мне и моя техническая библиотека",false);
        carButton.setOnClickListener(v -> showCarProfile());
        spacer(body,26);
        status = label(body,"● Не подключено",18,0xffffb86b);
        spacer(body,24);
        label(body,"ОБОРОТЫ ДВИГАТЕЛЯ",12,0xffaab4c4);
        rpm = label(body,"— об/мин",32,Color.WHITE);
        spacer(body,20);
        label(body,"ТЕМПЕРАТУРА ОЖ",12,0xffaab4c4);
        coolant = label(body,"— °C",32,Color.WHITE);
        spacer(body,18);
        lastUpdate = label(body,"Последний замер: нет данных",13,0xffaab4c4);
        spacer(body,24);
        connect = button(body,"Выбрать ELM327 и подключиться",true);
        disconnect = button(body,"Отключиться",false);
        connect.setOnClickListener(v -> selectAdapter());
        disconnect.setOnClickListener(v -> stopConnection());
        disconnect.setEnabled(false);
        spacer(body,14);
        label(body,"ГОЛОС VESTA · ГИБРИДНЫЙ ДИАЛОГ",14,Color.WHITE);
        speakButton = button(body,"🎤 Спросить Весту",true);
        speakButton.setOnClickListener(v -> startVoiceRecognition());
        voiceStatus = label(body,"Голос запускается…",12,0xffaab4c4);
        label(body,"Спроси «Что ты за машина?», «Какой двигатель?», «Как устроен робот?», «Что значит P0327?», «Какая сейчас температура?». Распознавание Android может использовать сеть.",12,0xff8090a4);
        spacer(body,18);
        label(body,"ТЕХНИЧЕСКИЙ СПРАВОЧНИК · ЛОКАЛЬНО",14,Color.WHITE);
        Button kbButton=button(body,"📖 Спросить по документации Весты",false);
        kbButton.setOnClickListener(v -> askKnowledgeDialog());
        label(body,"128 оригинальных карточек с источниками, условиями применения и неопределённостями. Это расширенный справочник, но не копия полного заводского руководства. Точный ЭБУ, ревизии AMT и STAG пока не подтверждены.",12,0xffaab4c4);
        spacer(body,18);
        label(body,"ОБЛАЧНЫЙ ИИ · НАСТРОЙКИ",14,Color.WHITE);
        gigaStatus=label(body,"GigaChat: не подключён",14,0xffaab4c4);
        gigaSettings = button(body,"⚙ GigaChat — личный бесплатный режим",true);
        gigaSettings.setOnClickListener(v -> configureGiga());
        gatewaySettings = button(body,"⚙ Другой ИИ через шлюз (может быть платным)",false);
        gatewaySettings.setOnClickListener(v -> configureGateway());
        askDeepSeek = button(body,"💬 Поговорить с Вестой (текст)",true);
        askDeepSeek.setOnClickListener(v -> askDeepSeekDialog());
        voiceDeepSeek = button(body,"Начать новый разговор",false);
        voiceDeepSeek.setOnClickListener(v -> { conversation.clear(); voiceStatus.setText("Начат новый разговор."); });
        Button memoryButton=button(body,"Память и приватность",false);
        memoryButton.setOnClickListener(v->memorySettings());
        voiceLoopButton=button(body,"Голосовая активация (экран открыт): выключена",false);
        voiceLoopButton.setOnClickListener(v->toggleWake());
        android.widget.CheckBox warning=new android.widget.CheckBox(this);warning.setText("Голосовое предупреждение: высокая температура ОЖ");body.addView(warning);warning.setOnCheckedChangeListener((b1,on)->alerts=on);
        label(body,"После настройки GigaChat или шлюза голосовые и текстовые вопросы могут отправляться в облако вместе с ограниченной телеметрией, справкой, недавними и подходящими сохранёнными репликами. Журнал обслуживания остаётся локальным. Отключить облако можно в настройках.",12,0xffaab4c4);
        spacer(body,14);
        history = button(body,"История измерений",false);
        history.setOnClickListener(v -> showHistory());
        export = button(body,"Поделиться CSV (до 300 измерений)",false);
        export.setOnClickListener(v -> exportCsv());
        spacer(body,14);
        label(body,"ОШИБКИ ДВИГАТЕЛЯ (только чтение)",14,Color.WHITE);
        readCodes = button(body,"Прочитать ошибки двигателя",false);
        readCodes.setEnabled(false);
        readCodes.setOnClickListener(v -> requestEngineCodes());
        Button scan=button(body,"Поиск блоков CAN (только чтение)",false);
        scan.setOnClickListener(v -> {
            if(!running||link==null){new AlertDialog.Builder(this).setMessage("Сначала подключи ELM327.").setPositiveButton("OK",null).show();return;}
            new AlertDialog.Builder(this).setTitle("Поиск блоков CAN").setMessage("Только на стоящем автомобиле, двигатель выключен, зажигание включено, стояночный тормоз затянут. Поиск по ограниченному списку адресов; отсутствие ответа не означает отсутствие блока. Не запускай другие диагностические приложения.").setNegativeButton("Отмена",null).setPositiveButton("Автомобиль стоит, начать",(d,w)->{scanRequested.set(true);}).show();
        });
        Button scanLast=button(body,"Последний отчёт поиска блоков",false);
        scanLast.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("CAN отчёт").setMessage(scanReport.isEmpty()?"Поиск ещё не выполнялся":scanReport).setPositiveButton("OK",null).show());
        Button analyze=button(body,"Обсудить последний CAN отчёт с ИИ",false);
        analyze.setOnClickListener(v->{if(scanReport.isEmpty()){voiceStatus.setText("Сначала выполни поиск CAN.");return;}new AlertDialog.Builder(this).setMessage("Отправить последний экспериментальный отчёт CAN в облако? Имена блоков не подтверждены.").setNegativeButton("Нет",null).setPositiveButton("Отправить",(di,w)->{shareCan=true;askCloud("Объясни последний отчёт CAN и ограничения диагностики");}).show();});
        codeHistory = button(body,"История ответов DTC",false);
        codeHistory.setOnClickListener(v -> showCodeHistory());
        label(body,"Mode 03: сохранённые ошибки только двигателя. Пустой/неоднозначный ответ не считается отсутствием ошибок. Ничего не стираем.",12,0xffaab4c4);
        spacer(body,16);
        label(body,"СОСТОЯНИЕ И ОБСЛУЖИВАНИЕ",14,Color.WHITE);
        healthCheck=button(body,"Оценить доступные данные",false);
        healthCheck.setOnClickListener(v->showHealth());
        serviceAdd=button(body,"Добавить обслуживание",false);
        serviceAdd.setOnClickListener(v->addMaintenanceDialog());
        serviceShow=button(body,"Журнал обслуживания",false);
        serviceShow.setOnClickListener(v->showMaintenance());
        label(body,"Советы основаны только на RPM, температуре ОЖ, последних сохранённых DTC и введённой истории. Нет доступа к давлению масла, фактическому пробегу, AMT и газовому ЭБУ.",12,0xffaab4c4);
        spacer(body,18);
        label(body,"История сохраняется только на телефоне. Запись примерно раз в 10 секунд, максимум 5000 последних измерений. Пропуски не заменяются нулями.",12,0xffaab4c4);
        spacer(body,24);
        details = label(body,"Режим: только чтение стандартных PID 010C / 0105. Данные АМТ и ГБО пока не подключены.",13,0xffaab4c4);
        spacer(body,22);
        label(body,"Без симуляции • Без управления ЭБУ • Проверяйте только на стоянке",12,0xff8090a4);
        spacer(body,20);
        label(body,"ДИАГНОСТИКА СОЕДИНЕНИЯ",14,Color.WHITE);
        diagnosticView = label(body,"Журнал пока пуст. Выберите ELM327.",12,0xffaab4c4);
        spacer(body,8);
        shareDiagnostic = button(body,"Поделиться журналом подключения",false);
        shareDiagnostic.setOnClickListener(v -> shareDiagnostics());
        setContentView(scroll);
        storageWorker.execute(()->{try{lastDtcRaw=database.mostRecentDtcRaw();}catch(Exception ignored){} });
        initializeVoice();
        restorePrivate();
        askBluetoothPermission();
    }
    private int dp(int n) { return (int)(getResources().getDisplayMetrics().density*n+0.5f); }
    private void spacer(LinearLayout parent,int height) { View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(height))); }
    private TextView label(LinearLayout p,String s,int size,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.START);
        p.addView(t,new LinearLayout.LayoutParams(-1,-2)); return t;
    }
    private Button button(LinearLayout p,String title,boolean primary) {
        Button b=new Button(this); b.setText(title); b.setAllCaps(false); b.setTextColor(primary ? Color.WHITE : 0xffcbd5e1);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary ? 0xff2563eb : 0xff30394a));
        p.addView(b,new LinearLayout.LayoutParams(-1,dp(54))); return b;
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
    private void clearValues() { runOnUiThread(()->{hotCount=0;lastHotSample=0;}); lastRpmValue=null;lastTempValue=null;lastFactAt=0L; runOnUiThread(()->{rpm.setText("— об/мин");coolant.setText("— °C");lastUpdate.setText("Последний замер: нет текущих данных");}); }
    private void startConnection(BluetoothDevice device) {
        stopConnection();
        final int token = generation.incrementAndGet();
        running = true;
        connect.setEnabled(false);
        disconnect.setEnabled(true);
        readCodes.setEnabled(false);
        dtcRequested.set(false);
        scanRequested.set(false);
        scanReport="";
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
                long lastSavedAt=0L;
                while (isCurrent(token)) {
                    if (scanRequested.getAndSet(false)) {
                        clearValues();
                        final String report=CanBlockScan.scan(c::command,()->isCurrent(token));
                        scanReport=report;
                        appendDiagnostic(report);
                        runOnUiThread(()->{if(isCurrent(token))new AlertDialog.Builder(this).setTitle("Результат поиска CAN").setMessage(report).setPositiveButton("Закрыть",null).show();});
                    }
                    if (dtcRequested.getAndSet(false)) readEngineCodes(c, token);
                    String rr=c.command("010C",3500);
                    Double r=ElmProtocol.parse(rr,0x0C);
                    String tt=c.command("0105",3500);
                    Double t=ElmProtocol.parse(tt,0x05);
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
        intent.putExtra(Intent.EXTRA_SUBJECT,"Vesta AI 0.2.2 — диагностика подключения");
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
        scanRequested.set(false);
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
        voiceStatus.setText("Подготавливаем русскую озвучку…");
        tts = new TextToSpeech(getApplicationContext(), result -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (result != TextToSpeech.SUCCESS || tts == null) {
                ttsReady = false;
                voiceStatus.setText("Синтез речи недоступен. Проверьте настройки TTS Android.");
                return;
            }
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){public void onStart(String id){runOnUiThread(()->stopWake());}public void onDone(String id){runOnUiThread(()->scheduleWake(1000));}public void onError(String id){runOnUiThread(()->scheduleWake(1500));}});
            int language = tts.setLanguage(new Locale("ru", "RU"));
            ttsReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED;
            voiceStatus.setText(ttsReady ? "Голос готов. Нажмите микрофон." : "Русский голос TTS не установлен. Откройте настройки синтеза речи Android.");
        }));
    }
    private void startVoiceRecognition() {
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
        voiceStatus.setText("Вы: " + q + "\nВеста (" + mode + "): " + answer);
        if(ttsReady && tts!=null) tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"vesta-answer");
        else scheduleWake(1200);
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
        final String can=includeCan?scanReport:"";
        setAiEnabled(false);
        voiceStatus.setText("Веста обдумывает вопрос…");
        aiWorker.execute(()->{
            String answer; boolean success=false;
            try {
                String excerpt=knowledge==null?"":knowledge.cloudExcerpt(q+" "+conversation.lastQuestion(),2400);
                if(!recalled.isEmpty())excerpt+="\nИсторические реплики (не факты о текущем состоянии): "+recalled;
                if(!can.isEmpty())excerpt+="\nИсторический экспериментальный CAN отчёт (не текущие данные, блоки не идентифицированы): "+can;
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
                        runOnUiThread(()->voiceStatus.setText("Сохранено обслуживание: "+task));
                    }catch(Exception ex){showDatabaseError(ex);}
                });
            }).show();
    }
    private void restorePrivate(){
        try{String saved=secure.get("memory");rememberConversation="yes".equals(secure.get("memory_enabled"));if(rememberConversation)conversation.restore(saved);String g=secure.get("giga");if(!g.isEmpty()){String[] a=g.split("\n",2);if(a.length==2&&GigaChatClient.validKey(a[1])&&java.util.Arrays.asList(GigaChatClient.MODELS).contains(a[0])){GigaChatClient candidate=new GigaChatClient(a[1],a[0]);setAiEnabled(false);gigaStatus.setText("GigaChat: проверка сохранённого ключа…");aiWorker.execute(()->{String error=null;try{candidate.check();}catch(Exception e){error=gigaError(e);}final String msg=error;runOnUiThread(()->{if(isDestroyed()||isFinishing())return;setAiEnabled(true);if(msg==null){giga=candidate;gigaStatus.setText("GigaChat: авторизация восстановлена");}else gigaStatus.setText("GigaChat: "+msg);});});}}}catch(Exception e){gigaStatus.setText("Не удалось открыть защищённое хранилище; введи ключ заново");}
    }
    private void memorySettings(){if(aiBusy)return;disableWake();new AlertDialog.Builder(this).setTitle("Локальная память").setMessage("До 60 сокращённых облачных пар реплик, шифрование Android Keystore. Старые записи можно посмотреть здесь; при включении памяти в облако также могут передаваться до двух подходящих старых реплик. Не вводи секреты в разговор.\n\n"+conversation.archive().replace('\u001e','\n')).setNeutralButton("Удалить всё",(d,w)->{conversation.erase();secure.remove("memory");secure.remove("memory_enabled");rememberConversation=false;}).setNegativeButton("Закрыть",null).setPositiveButton(rememberConversation?"Не сохранять далее":"Сохранять историю",(d,w)->{rememberConversation=!rememberConversation;if(!rememberConversation){secure.remove("memory");secure.remove("memory_enabled");}else try{secure.put("memory",conversation.archive());secure.put("memory_enabled","yes");}catch(Exception e){rememberConversation=false;}}).show();}
    private void checkTemperature(Double value){long now=android.os.SystemClock.elapsedRealtime();if(now-lastHotSample>10000)hotCount=0;lastHotSample=now;if(!alerts||value==null){hotCount=0;return;}if(value>=115){hotCount++;if(hotCount>=3&&!hotWarned){hotWarned=true;disableWake();String msg="Высокая температура охлаждающей жидкости по трём замерам. Безопасно остановись и проверь состояние двигателя. Это предупредительный порог, не заводская норма.";voiceStatus.setText(msg);if(ttsReady&&tts!=null)tts.speak(msg,TextToSpeech.QUEUE_FLUSH,null,"vesta-warning");}}else{hotCount=0;if(value<105)hotWarned=false;}}
    private void toggleWake(){if(wakeEnabled){disableWake();return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},121);voiceStatus.setText("Разреши микрофон, затем включи режим снова.");return;}if(!android.speech.SpeechRecognizer.isRecognitionAvailable(this)){voiceStatus.setText("Сервис распознавания недоступен");return;}new AlertDialog.Builder(this).setMessage("Режим слушает микрофон только при открытом экране приложения. Сервис Android может отправлять речь в сеть. Используй на стоянке; скажи Веста и вопрос одной фразой.").setNegativeButton("Нет",null).setPositiveButton("Включить",(d,w)->{wakeEnabled=true;voiceLoopButton.setText("Голосовая активация: включена");scheduleWake(300);}).show();}
    private void disableWake(){wakeEnabled=false;stopWake();if(voiceLoopButton!=null)voiceLoopButton.setText("Голосовая активация (экран открыт): выключена");}
    private void stopWake(){if(wake!=null){android.speech.SpeechRecognizer old=wake;wake=null;old.cancel();old.destroy();}}
    private final Runnable wakeTask=()->listenWake();
    private void scheduleWake(long delay){handler.removeCallbacks(wakeTask);if(wakeEnabled&&foreground)handler.postDelayed(wakeTask,delay);}
    private void listenWake(){if(!wakeEnabled||!foreground||isFinishing()||isDestroyed())return;if(aiBusy||(tts!=null&&tts.isSpeaking())){scheduleWake(1500);return;}if(wake!=null)return;try{final android.speech.SpeechRecognizer rec=android.speech.SpeechRecognizer.createSpeechRecognizer(this);wake=rec;rec.setRecognitionListener(new android.speech.RecognitionListener(){public void onReadyForSpeech(Bundle b){}public void onBeginningOfSpeech(){}public void onRmsChanged(float f){}public void onBufferReceived(byte[] b){}public void onEndOfSpeech(){}public void onPartialResults(Bundle b){}public void onEvent(int i,Bundle b){}public void onError(int i){if(wake!=rec)return;stopWake();if(i==9||i==5){disableWake();voiceStatus.setText("Голосовой режим остановлен: "+i);}else scheduleWake(2500);}public void onResults(Bundle b){if(wake!=rec)return;ArrayList<String> a=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);stopWake();if(a!=null&&!a.isEmpty()){String q=a.get(0).trim();if(q.toLowerCase(Locale.ROOT).matches("^веста[ ,.!?].+")){askCloud(q.substring(5).replaceFirst("^[ ,.!?]+",""));scheduleWake(2000);return;}}scheduleWake(1200);}});Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");rec.startListening(i);}catch(Exception e){disableWake();voiceStatus.setText("Голосовой режим недоступен");}}
    @Override protected void onResume(){super.onResume();foreground=true;}
    @Override protected void onPause(){foreground=false;disableWake();super.onPause();}
    @Override protected void onDestroy() { stopWake();handler.removeCallbacksAndMessages(null);stopConnection(); if(tts!=null){tts.stop();tts.shutdown();} worker.shutdownNow(); storageWorker.shutdown(); aiWorker.shutdownNow(); super.onDestroy(); }
}
