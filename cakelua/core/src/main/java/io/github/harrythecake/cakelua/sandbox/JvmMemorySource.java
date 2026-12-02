package io.github.harrythecake.cakelua.sandbox;

import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The game's heap after GC, from the JVM's garbage-collection notifications: after every collection, the heap pools'
 * usage at its end (this counts what survived, not garbage waiting for the next collection). When the JVM doesn't send
 * those notifications (not HotSpot), it falls back to the heap pools' "collection usage".
 * <p>
 * The readings are only as fresh as the last collection; with G1 a young collection still counts old-generation
 * garbage until the next mixed collection, which is why {@link HeapWatchdog} wants several readings in a row.
 */
public final class JvmMemorySource implements MemorySource {
	private static final String GC_NOTIFICATION = "com.sun.management.gc.notification";

	private static volatile JvmMemorySource shared;

	/** One source per game: its listeners stay registered for the JVM's lifetime. */
	public static JvmMemorySource shared() {
		JvmMemorySource s = shared;
		if (s != null) return s;
		synchronized (JvmMemorySource.class) {
			if (shared == null) shared = new JvmMemorySource();
			return shared;
		}
	}

	private final AtomicLong used = new AtomicLong(-1);
	private final AtomicLong collections = new AtomicLong();
	private final Set<String> heapPools = new HashSet<>();
	private final boolean notifications;

	private JvmMemorySource() {
		for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
			if (pool.getType() == MemoryType.HEAP) heapPools.add(pool.getName());
		}
		boolean listening = false;
		try {
			Class.forName("com.sun.management.GarbageCollectionNotificationInfo");
			for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
				if (gc instanceof NotificationEmitter emitter) {
					emitter.addNotificationListener(this::onNotification, n -> GC_NOTIFICATION.equals(n.getType()), null);
					listening = true;
				}
			}
		} catch (ClassNotFoundException | LinkageError | SecurityException e) {
			listening = false;
		}
		notifications = listening;
	}

	private void onNotification(Notification notification, Object handback) {
		if (!(notification.getUserData() instanceof CompositeData data)) return;
		com.sun.management.GarbageCollectionNotificationInfo info = com.sun.management.GarbageCollectionNotificationInfo.from(data);
		long total = 0;
		for (Map.Entry<String, MemoryUsage> e : info.getGcInfo().getMemoryUsageAfterGc().entrySet()) {
			if (heapPools.contains(e.getKey())) total += e.getValue().getUsed();
		}
		used.set(total);
		collections.incrementAndGet();
	}

	@Override
	public long usedAfterGc() {
		if (notifications) return used.get();
		long total = 0;
		boolean any = false;
		for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
			if (pool.getType() != MemoryType.HEAP) continue;
			MemoryUsage usage = pool.getCollectionUsage();
			if (usage == null) continue;
			total += usage.getUsed();
			any = true;
		}
		return any ? total : -1;
	}

	@Override
	public long collections() {
		if (notifications) return collections.get();
		long total = 0;
		for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) total += Math.max(0, gc.getCollectionCount());
		return total;
	}

	@Override
	public long max() {
		return Runtime.getRuntime().maxMemory();
	}

	/** Whether readings come from GC notifications (true on HotSpot JVMs, which Minecraft launchers use). */
	public boolean usesNotifications() {
		return notifications;
	}
}
