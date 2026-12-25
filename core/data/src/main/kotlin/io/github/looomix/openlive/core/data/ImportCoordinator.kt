package io.github.looomix.openlive.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 导入/刷新/删除的单飞协调器：所有会改动订阅与频道表的操作串行执行，
 * 避免内置源首次导入与手动刷新/删除并发时出现「删掉的源又回来」或重复写库。
 */
class ImportCoordinator {

    private val mutex = Mutex()
    private val _activeId = MutableStateFlow<String?>(null)

    /** 当前正在执行的操作 id（订阅 id 或 `delete:<id>`），空闲时为 null。 */
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    suspend fun <T> run(id: String, block: suspend () -> T): T = mutex.withLock {
        _activeId.value = id
        try {
            block()
        } finally {
            _activeId.value = null
        }
    }

    fun isActive(id: String): Boolean = _activeId.value == id
}