package com.ld.cardealer.infra.security;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public final class LockSupport {

    private LockSupport() {
    }

    public static void releaseAfterTransaction(DistributedLock.LockHandle handle) {
        if (handle == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    handle.close();
                }
            });
        } else {
            handle.close();
        }
    }

    public static List<DistributedLock.LockHandle> acquireAll(DistributedLock distributedLock,
                                                               Collection<String> keys,
                                                               Duration ttl) {
        List<String> ordered = new ArrayList<>(keys);
        Collections.sort(ordered);
        List<DistributedLock.LockHandle> handles = new ArrayList<>();
        for (String key : ordered) {
            DistributedLock.LockHandle handle = distributedLock.tryAcquire(key, ttl);
            if (handle == null) {
                for (DistributedLock.LockHandle acquired : handles) {
                    acquired.close();
                }
                throw DistributedLock.LockAcquisitionException.forKey(key);
            }
            handles.add(handle);
        }
        return handles;
    }

    public static void releaseAllAfterTransaction(List<DistributedLock.LockHandle> handles) {
        if (handles == null || handles.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    for (DistributedLock.LockHandle handle : handles) {
                        handle.close();
                    }
                }
            });
            return;
        }
        releaseAll(handles);
    }

    public static void releaseAll(List<DistributedLock.LockHandle> handles) {
        if (handles == null) {
            return;
        }
        for (DistributedLock.LockHandle handle : handles) {
            handle.close();
        }
    }
}
