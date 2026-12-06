package com.wafflehq.lightdeck.testutil

import com.wafflehq.lightdeck.data.db.PresetDao
import com.wafflehq.lightdeck.data.db.PresetEntity
import com.wafflehq.lightdeck.data.db.SeededGroupEntity
import com.wafflehq.lightdeck.data.hue.HueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.repository.BridgePairing
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.PresetRepository
import com.wafflehq.lightdeck.data.security.SecretCipher
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.BridgeInfo
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.preset.DefaultPresetNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeHueApi(var snapshot: HomeSnapshot = sampleSnapshot()) : HueBridgeApi {
    var fetchError: Exception? = null
    var commandError: Exception? = null
    var fetchCount = 0
    val commands = mutableListOf<Pair<ControlTarget, LightCommand>>()
    val recalledScenes = mutableListOf<String>()
    val motionChanges = mutableListOf<Pair<String, Boolean>>()

    override suspend fun fetchSnapshot(): HomeSnapshot {
        fetchCount++
        fetchError?.let { throw it }
        return snapshot
    }

    override suspend fun control(target: ControlTarget, command: LightCommand) {
        commandError?.let { throw it }
        commands += target to command
    }

    override suspend fun recallScene(sceneId: String) {
        commandError?.let { throw it }
        recalledScenes += sceneId
    }

    override suspend fun setMotionEnabled(motionId: String, enabled: Boolean) {
        commandError?.let { throw it }
        motionChanges += motionId to enabled
    }
}

class FakeApiFactory(val api: HueBridgeApi = FakeHueApi()) {
    val created = mutableListOf<BridgeConnection>()

    fun source(connections: Flow<BridgeConnection?> = MutableStateFlow(SampleConnection)): HueBridgeApiSource =
        object : HueBridgeApiSource {
            override val apis: Flow<HueBridgeApi?> = connections.map { connection ->
                connection?.let {
                    created += it
                    api
                }
            }
        }
}

class FakePresetDao : PresetDao {
    private val rows = MutableStateFlow<List<PresetEntity>>(emptyList())
    private val seeded = mutableSetOf<String>()
    private var nextId = 1L

    val all: List<PresetEntity> get() = rows.value

    override fun observeAll(): Flow<List<PresetEntity>> =
        rows.map { list -> list.sortedWith(compareBy<PresetEntity> { it.groupId }.thenBy { it.sortOrder }.thenBy { it.id }) }

    override suspend fun forGroup(groupId: String): List<PresetEntity> =
        rows.value.filter { it.groupId == groupId }.sortedWith(compareBy<PresetEntity> { it.sortOrder }.thenBy { it.id })

    override suspend fun byId(id: Long): PresetEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun maxSortOrder(groupId: String): Int =
        rows.value.filter { it.groupId == groupId }.maxOfOrNull { it.sortOrder } ?: -1

    override suspend fun insert(preset: PresetEntity): Long {
        val id = nextId++
        rows.value = rows.value + preset.copy(id = id)
        return id
    }

    override suspend fun insertAll(presets: List<PresetEntity>) {
        presets.forEach { insert(it) }
    }

    override suspend fun update(preset: PresetEntity) {
        rows.value = rows.value.map { if (it.id == preset.id) preset else it }
    }

    override suspend fun updateAll(presets: List<PresetEntity>) {
        val byId = presets.associateBy { it.id }
        rows.value = rows.value.map { byId[it.id] ?: it }
    }

    override suspend fun delete(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun seededGroupIds(): List<String> = seeded.toList()

    override suspend fun markSeeded(groups: List<SeededGroupEntity>) {
        seeded += groups.map { it.groupId }
    }
}

class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "enc:" + plain.reversed()

    override fun decrypt(encoded: String): String? =
        if (encoded.startsWith("enc:")) encoded.removePrefix("enc:").reversed() else null
}

class FakeBridgePairing : BridgePairing {
    var discovered: List<DiscoveredBridge> = emptyList()
    var discoverError: Exception? = null
    var inspectResult: BridgeInfo = SampleBridgeInfo
    var inspectError: Exception? = null
    val pairResults = ArrayDeque<Any>()
    var keyError: Exception? = null
    var disconnected = 0
    val inspectedHosts = mutableListOf<String>()
    var pairAttempts = 0
    val usedKeys = mutableListOf<String>()

    override suspend fun discover(): List<DiscoveredBridge> {
        discoverError?.let { throw it }
        return discovered
    }

    override suspend fun inspect(host: String): BridgeInfo {
        inspectedHosts += host
        inspectError?.let { throw it }
        return inspectResult.copy(host = host)
    }

    override suspend fun pair(info: BridgeInfo): BridgeConnection {
        pairAttempts++
        val next = pairResults.removeFirstOrNull()
        if (next is Exception) throw next
        return SampleConnection
    }

    override suspend fun connectWithKey(info: BridgeInfo, appKey: String): BridgeConnection {
        usedKeys += appKey
        keyError?.let { throw it }
        return SampleConnection.copy(appKey = appKey)
    }

    override suspend fun disconnect() {
        disconnected++
    }
}

val TestPresetNames = DefaultPresetNames(bright = "Bright", warm = "Warm", dimmed = "Dimmed", evening = "Evening")

fun presetRepository(dao: FakePresetDao = FakePresetDao()) = PresetRepository(dao) { TestPresetNames }

fun homeRepository(
    scope: CoroutineScope,
    connection: Flow<BridgeConnection?> = MutableStateFlow(SampleConnection),
    factory: FakeApiFactory = FakeApiFactory(),
    presets: PresetRepository = presetRepository(),
    observer: com.wafflehq.lightdeck.data.history.SnapshotObserver = com.wafflehq.lightdeck.data.history.SnapshotObserver.None,
    clock: () -> Long = { 0L },
    interval: Long = 100L,
) = HomeRepository(factory.source(connection), presets, scope, observer, clock) { interval }

class FakeLightEventDao : com.wafflehq.lightdeck.data.db.LightEventDao {
    private val rows = MutableStateFlow<List<com.wafflehq.lightdeck.data.db.LightEventEntity>>(emptyList())

    override suspend fun insertAll(events: List<com.wafflehq.lightdeck.data.db.LightEventEntity>) {
        rows.value = rows.value + events
    }

    override suspend fun latestPerLight() = rows.value.groupBy { it.lightId }.map { (_, list) -> list.maxBy { it.timestamp } }

    override suspend fun latestBefore(before: Long) =
        rows.value.filter { it.timestamp < before }.groupBy { it.lightId }.map { (_, list) -> list.maxBy { it.timestamp } }

    override fun observeBetween(from: Long, to: Long): Flow<List<com.wafflehq.lightdeck.data.db.LightEventEntity>> =
        rows.map { list -> list.filter { it.timestamp in from until to }.sortedBy { it.timestamp } }

    override suspend fun deleteOlderThan(before: Long) {
        rows.value = rows.value.filter { it.timestamp >= before }
    }
}
