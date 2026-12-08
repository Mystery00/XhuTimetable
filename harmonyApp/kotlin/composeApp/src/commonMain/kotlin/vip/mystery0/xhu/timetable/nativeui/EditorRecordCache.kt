package vip.mystery0.xhu.timetable.nativeui

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class CourseRecordKey(val studentId: String, val year: Int, val term: Int, val courseId: Long)
internal data class ThingRecordKey(val studentId: String, val thingId: Long)

/** 同一会话的快照共用会话标识，每次成功写入后更换快照。 */
internal class EditorCacheSnapshot(internal val session: Any, internal val revision: Long = 0L)

internal class EditorRecordCache<K : Any, V : Any>(private val capacity: Int = 128) {
    private val lock = SynchronizedObject()
    private val entries = LinkedHashMap<K, V>()
    private val lastChange = LinkedHashMap<K, Long>()
    private var forgottenRevision = 0L
    private class ActiveRecord {
        val writes = Mutex()
        var users = 0
        var revision = 0L
    }
    private val active = mutableMapOf<K, ActiveRecord>()
    private var current = EditorCacheSnapshot(Any())

    init {
        require(capacity > 0)
    }

    fun snapshot(): EditorCacheSnapshot = synchronized(lock) { current }

    fun isCurrent(snapshot: EditorCacheSnapshot): Boolean = synchronized(lock) {
        snapshot.session === current.session
    }

    fun get(snapshot: EditorCacheSnapshot, key: K): V? = synchronized(lock) {
        if (snapshot.session === current.session) touch(key) else null
    }

    fun remember(
        snapshot: EditorCacheSnapshot,
        records: Map<K, V>,
        completeScope: ((K) -> Boolean)? = null,
    ) = synchronized(lock) {
        if (snapshot.session === current.session && snapshot.revision >= forgottenRevision) {
            // 完整清单也能确认缺失的记录，须同时作废尚未返回的旧查询。
            val removed = if (completeScope == null) emptyList() else
                (entries.keys + active.keys).filter { key ->
                    key !in records && completeScope(key) && (lastChange[key] ?: 0L) <= snapshot.revision
                }
            records.forEach { (key, value) ->
                if ((lastChange[key] ?: 0L) <= snapshot.revision) put(key, value)
            }
            removed.forEach { key ->
                entries.remove(key)
                recordChange(key)
            }
        }
    }

    suspend fun find(snapshot: EditorCacheSnapshot, key: K, load: suspend () -> V?): V? {
        val (slot, beforeLoad) = synchronized(lock) {
            if (snapshot.session !== current.session) return null
            touch(key)?.let { return it }
            val record = acquire(key)
            record to record.revision
        }
        try {
            val value = load()
            return synchronized(lock) {
                when {
                    snapshot.session !== current.session -> null
                    beforeLoad != slot.revision -> touch(key)
                    value != null -> value.also { put(key, it) }
                    else -> null
                }
            }
        } finally {
            release(key, slot)
        }
    }

    /** 同一记录的保存和删除按顺序执行。新建尚无记录编号。 */
    suspend fun <T> withWrite(snapshot: EditorCacheSnapshot, key: K?, action: suspend () -> T): T {
        val slot = synchronized(lock) {
            check(snapshot.session === current.session) { "账号已变更，请刷新列表后重试" }
            key?.let { acquire(it) }
        }
        if (key == null || slot == null) return action()
        try {
            return slot.writes.withLock {
                check(isCurrent(snapshot)) { "账号已变更，请刷新列表后重试" }
                action()
            }
        } finally {
            release(key, slot)
        }
    }

    fun updated(snapshot: EditorCacheSnapshot, key: K, value: V) = synchronized(lock) {
        if (snapshot.session === current.session) {
            recordChange(key)
            put(key, value)
        }
    }

    fun deleted(snapshot: EditorCacheSnapshot, key: K) {
        synchronized(lock) {
            if (snapshot.session === current.session) {
                recordChange(key)
                entries.remove(key)
            }
        }
    }

    fun clear() = synchronized(lock) {
        current = EditorCacheSnapshot(Any())
        entries.clear()
        lastChange.clear()
        forgottenRevision = 0L
        active.clear()
    }

    private fun acquire(key: K): ActiveRecord =
        active.getOrPut(key) { ActiveRecord() }.also { it.users++ }

    private fun release(key: K, slot: ActiveRecord) = synchronized(lock) {
        slot.users--
        if (slot.users == 0 && active[key] === slot) active.remove(key)
    }

    private fun recordChange(key: K) {
        current = EditorCacheSnapshot(current.session, current.revision + 1)
        active[key]?.revision = current.revision
        lastChange.remove(key)
        lastChange[key] = current.revision
        // 仅保留最近变更的键。更早的分页不能再可靠区分哪些记录已被修改或删除。
        if (lastChange.size > capacity) {
            val oldest = lastChange.keys.first()
            forgottenRevision = lastChange.getValue(oldest)
            lastChange.remove(oldest)
        }
    }

    private fun touch(key: K): V? = entries.remove(key)?.also { entries[key] = it }

    private fun put(key: K, value: V) {
        entries.remove(key)
        entries[key] = value
        if (entries.size > capacity) entries.remove(entries.keys.first())
    }
}
