package com.lean.board;

import java.util.concurrent.atomic.AtomicInteger;

/** 并发小工具：只使用 API 21 就有的原子操作，避免高版本 JDK 方法在旧系统上崩溃。 */
public final class Concurrency {

    private Concurrency() {
    }

    /** 把 target 更新为 max(当前值, value)，CAS 循环无锁。 */
    public static void raiseMax(AtomicInteger target, int value) {
        int cur;
        while (value > (cur = target.get()) && !target.compareAndSet(cur, value)) {
            // 被别的线程抢先更新，重新读取当前值再比较
        }
    }
}
