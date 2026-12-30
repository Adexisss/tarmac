package com.shilapi.xcertplay.simulationtest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/** Real-device lifecycle tests. Runs only against testBuildType=simulation; never authenticates. */
public final class SimulationInstrumentation extends Instrumentation {
    private Object runtime;
    private Class<?> runtimeClass;
    private Class<? extends Enum> eventClass;
    private int current = 0;
    private int failed = 0;
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private Object invoke(String name, Class<?>[] types, Object... args) throws Exception {
        return runtimeClass.getMethod(name, types).invoke(runtime,args);
    }
    private void main(Runnable body) {
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(() -> { try {body.run();} catch(Throwable t) {error.set(t);} });
        if(error.get()!=null) throw new AssertionError(error.get());
        waitForIdleSync();
    }
    private void command(String name) {
        main(() -> {try {invoke("dispatch",new Class<?>[]{eventClass},Enum.valueOf(eventClass,name));} catch(Exception e) {throw new RuntimeException(e);} });
    }
    private int starts() throws Exception { return (Integer)invoke("getStarts",new Class<?>[]{}); }
    private String snapshot() throws Exception { return (String)invoke("snapshot",new Class<?>[]{}); }
    private void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
    private void test(String name, Checked body) {
        Bundle status=new Bundle(); status.putString("class",getClass().getName()); status.putString("test",name);
        status.putInt("numtests",6);status.putInt("current",++current); status.putString("id","JunsunSimulation");sendStatus(1,status);
        try { body.run(); sendStatus(0,status); }
        catch(Throwable t) { failed++;status.putString("stack",t.toString());sendStatus(-2,status); }
    }
    @Override public void onStart() {
        try {
            runtimeClass=Class.forName("com.shilapi.xcertplay.SimulationRuntime");
            runtime=runtimeClass.getField("INSTANCE").get(null);
            eventClass=(Class<? extends Enum>)Class.forName("com.shilapi.xcertplay.SimulationEvent");
            for(boolean enabled:new boolean[]{false,true}) {
                final String suffix=enabled?"ON":"OFF";
                test("realHostStart_"+suffix,() -> {
                    command("MANUAL_DISCONNECT");SystemClock.sleep(400);
                    main(() -> {try {invoke("profile",new Class<?>[]{boolean.class},enabled);invoke("connect",new Class<?>[]{});} catch(Exception e) {throw new RuntimeException(e);} });
                    SystemClock.sleep(1200);waitForIdleSync();
                    require(snapshot().contains("live=1"),snapshot());
                });
                test("realActivityRecreation_"+suffix,() -> {
                    command("SESSION_ACTIVE");int before=starts();String previousOwner=owner(snapshot());
                    command("ACTIVITY_RECREATION");SystemClock.sleep(800);waitForIdleSync();
                    require(starts()==before,"Recreation duplicated controller: "+snapshot());
                    require(!previousOwner.isEmpty() && !previousOwner.equals(owner(snapshot())),"Owner was not recreated: "+snapshot());
                    require(snapshot().contains("active=true"),snapshot());
                    command("REVERSE_CAMERA_ON");command("REVERSE_CAMERA_OFF");
                    require(starts()==before,"Camera overlay restarted transport");
                });
                test("pendingRetryAndManualCancel_"+suffix,() -> {
                    command("TRANSPORT_ERROR");
                    require(snapshot().contains("WAITING_RECONNECT"),snapshot());
                    command("MANUAL_DISCONNECT");int before=starts();SystemClock.sleep(2300);
                    command("PHONE_RETURNED");command("WIFI_READY");
                    require(starts()==before,"Late retry violated manual disconnect");
                    require(snapshot().contains("live=0"),snapshot());
                });
            }
        } catch(Throwable t) { failed++; Bundle error=new Bundle();error.putString("stream",t.toString());sendStatus(-1,error); }
        Bundle result=new Bundle();result.putString("stream","Tests run: "+current+", Failures: "+failed+"\n");
        result.putInt("junsun.failures",failed);
        finish(failed==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private String owner(String state) {
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("owner=(\\d+)").matcher(state);
        return m.find()?m.group(1):"";
    }
    private interface Checked {void run() throws Exception;}
}
