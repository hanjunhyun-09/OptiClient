package dev.opticlient.core;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;

/**
 * 컴퓨터 CPU · 램 사용량. 값 읽기가 느릴 수 있어서 게임 스레드가 아닌 백그라운드 스레드에서 1초마다 읽는다.
 * HUD 가 5초 넘게 안 물어보면(모듈 꺼짐) 읽기를 쉰다.
 */
final class SystemStats {
    /** 0~1, 모르면 -1 */
    static volatile double cpu = -1;
    static volatile double procCpu = -1;
    /** 바이트, 모르면 -1 */
    static volatile long ramUsed = -1;
    static volatile long ramTotal = -1;

    private static volatile long lastAsk;
    private static Thread thread;

    private SystemStats() {
    }

    static void touch() {
        lastAsk = System.currentTimeMillis();
        if (thread != null) return;
        synchronized (SystemStats.class) {
            if (thread != null) return;
            thread = new Thread(SystemStats::loop, "OptiClient-SystemStats");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            thread.start();
        }
    }

    private static Method find(Class<?> c, String... names) {
        for (String n : names) {
            try {
                return c.getMethod(n);
            } catch (Throwable ignored) {
                // 다음 이름
            }
        }
        return null;
    }

    private static double num(Method m, Object bean) {
        if (m == null) return -1;
        try {
            Object v = m.invoke(bean);
            return v instanceof Number ? ((Number) v).doubleValue() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void loop() {
        Object bean;
        Method mCpu, mProc, mTotal, mFree;
        try {
            bean = ManagementFactory.getOperatingSystemMXBean();
            Class<?> c = Class.forName("com.sun.management.OperatingSystemMXBean");
            mCpu = find(c, "getCpuLoad", "getSystemCpuLoad");
            mProc = find(c, "getProcessCpuLoad");
            mTotal = find(c, "getTotalMemorySize", "getTotalPhysicalMemorySize");
            mFree = find(c, "getFreeMemorySize", "getFreePhysicalMemorySize");
        } catch (Throwable t) {
            return; // 이 자바에서는 못 읽음 → "-" 표시
        }
        boolean first = true;
        while (true) {
            try {
                if (System.currentTimeMillis() - lastAsk < 5000) {
                    // 램은 바로 읽히고, CPU 는 윈도우에서 처음 한 번이 1~2초 걸려서 램을 먼저 읽는다
                    double total = num(mTotal, bean);
                    double free = num(mFree, bean);
                    if (total > 0 && free >= 0) {
                        ramTotal = (long) total;
                        ramUsed = (long) (total - free);
                    }
                    double c = num(mCpu, bean);
                    double p = num(mProc, bean);
                    if (first) {
                        first = false; // 첫 번째 값은 비교할 기준이 없어 0 이 나온다 → 버림
                    } else {
                        procCpu = p < 0 || p > 1 ? -1 : p;
                        // 전체가 게임 몫보다 작게 나오는 경우(측정 시점 차이) 게임 몫에 맞춘다
                        cpu = c < 0 || c > 1 ? -1 : Math.max(c, procCpu);
                    }
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable ignored) {
                // 다음 번에 다시
            }
        }
    }
}
