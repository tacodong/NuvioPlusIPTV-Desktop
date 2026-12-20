package com.nuvio.app.features.sharing

import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.serialization.json.*

/** Native settings adapter and portable transfer logic, with injectable stores for desktop tests. */
internal class DesktopSharingStore(
    private val store: (String) -> DesktopStorage.Store,
    private val slots: () -> Map<Int, String>,
    private val activeProfile: () -> Int,
    private val readLive: (Int, List<SharingField>) -> Map<String, JsonElement> = { _, _ -> emptyMap() },
    private val writeLive: (Int, List<SharingField>, Map<String, JsonElement>, Boolean) -> Unit = { _, _, _, _ -> },
    private val refreshOwner: (String) -> Unit = {},
    private val reloadActive: () -> Unit = {},
    private val consume: (JsonObject, List<SharingTransfer.Incoming>) -> Unit = { _, _ -> },
) {
    fun read(profile: Int, fields: List<SharingField>): Map<String, JsonElement> = buildMap {
        val rules = SharingPolicy.current
        val roots = fields.filter { it in DesktopSharingKeys.nativeFields }.groupBy { field ->
            DesktopSharingKeys.file(field) to DesktopSharingKeys.key(field, profile, rules.scope(field, profile) == SharingScope.ALL_PROFILES)
        }
        for ((root, leaves) in roots) {
            val raw = store(root.first).getRawString(root.second)
            val value = raw?.let { DesktopSharingValues.decode(it, DesktopSharingValues.type(leaves.first())) }
            putAll(SharingSnapshot.readMany(value, leaves))
        }
    }

    fun write(profile: Int, fields: List<SharingField>, values: Map<String, JsonElement>, guard: () -> Unit = {}, shared: Boolean = false) {
        require(fields.all { it in DesktopSharingKeys.nativeFields })
        for ((file, group) in fields.groupBy(DesktopSharingKeys::file)) {
            guard()
            store(file).updateRaw(strict = true) { raw ->
                val edits = buildMap {
                    for ((key, leaves) in group.groupBy { DesktopSharingKeys.key(it, profile, shared) }) {
                        val type = DesktopSharingValues.type(leaves.first())
                        val old = raw(key)?.let { DesktopSharingValues.decode(it, type) }
                        val next = SharingSnapshot.patch(old, leaves, values)
                        if (old != next) put(key, next?.let { DesktopSharingValues.encode(it, type) })
                    }
                }
                guard()
                edits
            }
            if (profile == activeProfile() || shared || group.any { !it.profiled })
                group.map { it.owner }.distinct().forEach(refreshOwner)
        }
    }

    fun forgetProfile(profile: Int) {
        for ((file, fields) in DesktopSharingKeys.nativeFields.filter { it.profiled }.groupBy(DesktopSharingKeys::file)) {
            store(file).updateRaw(strict = true) { fields.associate { DesktopSharingKeys.key(it, profile) to null } }
        }
    }

    fun export(backup:Boolean): JsonObject = buildJsonObject {
        for(profile in slots().keys.ifEmpty { setOf(1) }) {
            val fields=SharingCatalog.fields.filter { DesktopSharingKeys.supports(it) && !it.deviceWideSportsHideScores && (it.profiled || profile==1) && (if(backup) !it.ownerManaged && (it.owner!="live" || it.profiled) else it.canBridge) && (backup || SharingPolicy.current.canSync(it,profile)) &&
                (backup || SharingPolicy.current.isManaged(it,profile) || (it.owner.startsWith("native:") && it.coreFeature in setOf("home_catalog_settings","library_display_settings","torrent_settings","discover_selection","sentry","profile_preferences"))) }
            val values=read(profile,fields.filter { it.owner!="live" })+readLive(profile,fields.filter { it.owner=="live" })
            for(field in fields) put(SharingTransfer.wire(field,profile),SharingTransfer.entry(field,profile,values[field.id],if(field.profiled && SharingPolicy.current.scope(field,profile)!=SharingScope.ALL_PROFILES) slots()[profile] else null))
        }
    }
    fun restore(data: JsonObject,backup:Boolean) {
        val entries=data.mapNotNull { (k,v) ->
            val field = SharingTransfer.bridge(k)?.first ?: return@mapNotNull null
            if (!DesktopSharingKeys.supports(field)) return@mapNotNull null
            SharingTransfer.incoming(k,v,backup)
        }
        val roster = slots()
        val profiles = roster.keys.ifEmpty { setOf(1) }
        val existing=entries.filter { e -> e.profile in profiles && (!e.field.profiled || e.shared || e.identity!=null && roster[e.profile]==e.identity) }
        if(existing.isEmpty()) return
        var rules=SharingPolicy.current
        val prior=rules
        val pinned=if(backup) emptyList() else existing.filter {it.field.profiled && it.scope==SharingScope.ALL_PROFILES}
            .flatMap {e->prior.privateSyncOverrides(e.field,profiles).map {e.field to it}}.distinct()
        for((field,profile) in pinned) {
            val values=if(field.owner=="live") readLive(profile,listOf(field)) else read(profile,listOf(field))
            if(field.owner=="live") writeLive(profile,listOf(field),values,false) else write(profile,listOf(field),values)
            rules=rules.withScope(field,profile,SharingScope.THIS_PROFILE).manage(field,profile)
        }
        for(e in existing) if(e.field.profiled) rules=if(e.shared) rules.copy(allProfiles=rules.allProfiles+e.field.id,revision=rules.revision+1) else if(e.scope==SharingScope.ALL_PROFILES) rules.join(e.field,e.profile) else rules.withScope(e.field,e.profile,SharingScope.THIS_PROFILE).manage(e.field,e.profile)
        var refresh=false
        for((slot,group) in existing.groupBy {it.profile to (it.scope==SharingScope.ALL_PROFILES)}) {
            if(slot.first==activeProfile() || slot.second) refresh=true
            val values=group.mapNotNull {e->e.value?.let {e.field.id to it}}.toMap()
            val live=group.filter {it.field.owner=="live"}.map {it.field}
            val native=group.filter {it.field.owner!="live"}.map {it.field}
            writeLive(slot.first,live,values,slot.second)
            write(slot.first,native,values,shared=slot.second)
        }
        if(rules.encode()!=SharingPolicy.current.encode()) SharingPolicy.saveNow(rules)
        consume(data, existing)
        if(refresh) reloadActive()
    }
}
