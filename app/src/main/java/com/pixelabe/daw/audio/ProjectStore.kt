package com.pixelabe.daw.audio

import android.content.Context
import com.pixelabe.daw.model.AbeDrumKit
import com.pixelabe.daw.model.ArrangeClipUi
import com.pixelabe.daw.model.ClickStyleOption
import com.pixelabe.daw.model.DrumUiState
import com.pixelabe.daw.model.FxPreset
import com.pixelabe.daw.model.FxRackUiState
import com.pixelabe.daw.model.LayerState
import com.pixelabe.daw.model.ProjectSummary
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.SynthUiState
import com.pixelabe.daw.model.TimeSignatureOption
import com.pixelabe.daw.model.defaultTracks
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProjectStore(private val context: Context) {

    private val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    private val presetsFile: File
        get() = File(context.filesDir, "fx_presets.json")

    private fun slugify(name: String): String =
        name.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "jam_session" }

    fun loadCustomPresets(): List<FxPreset> {
        if (!presetsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(presetsFile.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                FxPreset(
                    name = o.optString("name", "Custom ${i + 1}"),
                    fx = fxFromJson(o.optJSONObject("fx")),
                    isCustom = true,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPreset(name: String, fx: FxRackUiState): List<FxPreset> {
        val clean = name.trim().take(24).ifBlank { "My Tone" }
        val existing = loadCustomPresets().filterNot { it.name.equals(clean, ignoreCase = true) }
        val updated = existing + FxPreset(clean, fx, isCustom = true)
        val arr = JSONArray()
        updated.forEach { p ->
            arr.put(JSONObject().apply {
                put("name", p.name)
                put("fx", fxToJson(p.fx))
            })
        }
        presetsFile.writeText(arr.toString(2))
        return updated
    }

    fun listProjects(): List<ProjectSummary> {
        val fmt = SimpleDateFormat("MMM d · HH:mm", Locale.US)
        return projectsRoot.listFiles()
            ?.filter { it.isDirectory && File(it, "project.json").exists() }
            ?.sortedByDescending { File(it, "project.json").lastModified() }
            ?.map { dir ->
                val metaFile = File(dir, "project.json")
                val name = runCatching {
                    JSONObject(metaFile.readText()).optString("name", dir.name)
                }.getOrDefault(dir.name)
                ProjectSummary(
                    slug = dir.name,
                    name = name,
                    updatedLabel = fmt.format(Date(metaFile.lastModified())),
                )
            } ?: emptyList()
    }

    fun saveProject(state: StudioUiState, engine: NativeEngine): Result<String> {
        return try {
            val cleanName = state.projectName.trim().ifBlank { "Guitar Jam" }
            val dir = File(projectsRoot, slugify(cleanName)).apply { mkdirs() }

            for (l in 0 until 6) {
                val wavFile = File(dir, "layer_${l}.wav")
                val tr = state.tracks[l]
                if (tr.layerState != LayerState.EMPTY) {
                    engine.nativeSaveLayerWav(l, wavFile.absolutePath)
                } else if (wavFile.exists()) {
                    wavFile.delete()
                }
            }

            val root = JSONObject().apply {
                put("version", 4)
                put("name", cleanName)
                put("bpm", state.bpm.toDouble())
                put("loopBars", state.loopBars)
                put("freeLength", state.freeLength)
                put("timeSig", state.timeSig.beatsPerBar)
                put("countInBars", state.countInBars)
                put("metronome", state.metronomeEnabled)
                put("metronomeVolume", state.metronomeVolume.toDouble())
                put("clickStyle", state.clickStyle.code)
                put("accentBeat1", state.accentBeat1)
                put("swing", state.swing.toDouble())
                put("selectedLayerCount", state.selectedLayerCount)
                put("arrangeTotalBars", state.arrangeTotalBars)

                val tracksArr = JSONArray()
                state.tracks.forEach { tr ->
                    tracksArr.put(JSONObject().apply {
                        put("name", tr.name)
                        put("gain", tr.gain.toDouble())
                        put("pan", tr.pan.toDouble())
                        put("muted", tr.muted)
                        put("solo", tr.solo)
                        put("recordedBars", tr.recordedBars)
                        put("clipStartFrac", tr.clipStartFrac.toDouble())
                        put("clipEndFrac", tr.clipEndFrac.toDouble())
                        put("speedMode", tr.speedMode)
                        put("reverse", tr.reverse)
                        put("nudgeMs", tr.nudgeMs.toDouble())
                        put("triggerCond", tr.triggerCond.code)
                        put("fx", fxToJson(tr.fx))
                    })
                }
                put("tracks", tracksArr)

                val drumObj = JSONObject().apply {
                    put("enabled", state.drums.enabled)
                    put("kit", state.drums.activeKit.name)
                    val padsArr = JSONArray()
                    state.drums.patterns.forEach { padSteps ->
                        val stArr = JSONArray()
                        padSteps.forEach { stArr.put(it) }
                        padsArr.put(stArr)
                    }
                    put("patterns", padsArr)
                }
                put("drums", drumObj)

                val synthObj = JSONObject().apply {
                    put("enabled", state.synth.enabled)
                    put("waveMix", state.synth.waveMix.toDouble())
                    put("cutoff", state.synth.cutoff.toDouble())
                    put("decay", state.synth.decay.toDouble())
                    put("drive", state.synth.drive.toDouble())
                    put("scale", state.synth.scale.name)
                    put("rootMidi", state.synth.rootMidi)
                    val stArr = JSONArray()
                    state.synth.seqNotes.forEach { stArr.put(it) }
                    put("seqNotes", stArr)
                }
                put("synth", synthObj)

                val arrClips = JSONArray()
                state.arrangeClips.forEach { cl ->
                    arrClips.put(JSONObject().apply {
                        put("trackIdx", cl.trackIdx)
                        put("startBar", cl.startBar)
                        put("trimStartBars", cl.trimStartBars)
                        put("lengthBars", cl.lengthBars)
                        put("gain", cl.gain.toDouble())
                    })
                }
                put("arrangeClips", arrClips)
            }

            File(dir, "project.json").writeText(root.toString(2))
            Result.success("Saved \"$cleanName\"")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun loadProject(
        slug: String,
        currentState: StudioUiState,
        engine: NativeEngine,
    ): Result<StudioUiState> {
        return try {
            val dir = File(projectsRoot, slug)
            val metaFile = File(dir, "project.json")
            if (!metaFile.exists()) error("Project file missing")
            val root = JSONObject(metaFile.readText())

            engine.nativeStopTransport()

            val name = root.optString("name", slug)
            val bpm = root.optDouble("bpm", 120.0).toFloat().coerceIn(40f, 220f)
            val freeLength = root.optBoolean("freeLength", false)
            val loopBars = root.optInt("loopBars", 8).coerceIn(1, 32)
            val tsBeats = root.optInt("timeSig", 4)
            val timeSig = TimeSignatureOption.entries.firstOrNull { it.beatsPerBar == tsBeats }
                ?: TimeSignatureOption.FOUR_FOUR
            val countInBars = root.optInt("countInBars", 2).coerceIn(0, 2)
            val metronome = root.optBoolean("metronome", true)
            val metroVol = root.optDouble("metronomeVolume", 0.65).toFloat()
            val clickCode = root.optInt("clickStyle", 0)
            val clickStyle = ClickStyleOption.entries.firstOrNull { it.code == clickCode }
                ?: ClickStyleOption.CLASSIC
            val accent = root.optBoolean("accentBeat1", true)
            val swing = root.optDouble("swing", 0.0).toFloat()
            val layerCount = root.optInt("selectedLayerCount", 1).coerceIn(1, 6)
            val arrTotalBars = root.optInt("arrangeTotalBars", 32).coerceIn(8, 128)

            engine.nativeSetBpm(bpm)
            engine.nativeSetTimeSignature(timeSig.beatsPerBar)
            engine.nativeSetLoopBars(if (freeLength) 0 else loopBars)
            engine.nativeSetCountInBars(countInBars)
            engine.nativeSetMetronome(metronome)
            engine.nativeSetMetronomeVolume(metroVol)
            engine.nativeSetClickStyle(clickStyle.code)
            engine.nativeSetAccentFirstBeat(accent)
            engine.nativeSetSwing(swing)

            val baseTracks = defaultTracks().toMutableList()
            val tracksArr = root.optJSONArray("tracks")
            if (tracksArr != null) {
                for (i in 0 until minOf(tracksArr.length(), baseTracks.size)) {
                    val o = tracksArr.getJSONObject(i)
                    val fx = fxFromJson(o.optJSONObject("fx"))
                    val gain = o.optDouble("gain", 0.85).toFloat()
                    val pan = o.optDouble("pan", 0.0).toFloat()
                    val muted = o.optBoolean("muted", false)
                    val solo = o.optBoolean("solo", false)
                    val recBars = o.optInt("recordedBars", 0)
                    val clipS = o.optDouble("clipStartFrac", 0.0).toFloat()
                    val clipE = o.optDouble("clipEndFrac", 1.0).toFloat()
                    val spMode = o.optInt("speedMode", 1)
                    val rev = o.optBoolean("reverse", false)
                    val nudge = o.optDouble("nudgeMs", 0.0).toFloat()
                    val tCondCode = o.optInt("triggerCond", 0)
                    val tCond = com.pixelabe.daw.model.TriggerConditionOption.entries.firstOrNull { it.code == tCondCode }
                        ?: com.pixelabe.daw.model.TriggerConditionOption.ALWAYS
                    val trName = o.optString("name", baseTracks[i].name)

                    baseTracks[i] = baseTracks[i].copy(
                        name = trName, gain = gain, pan = pan, muted = muted, solo = solo,
                        recordedBars = recBars, clipStartFrac = clipS, clipEndFrac = clipE,
                        speedMode = spMode, reverse = rev, nudgeMs = nudge, triggerCond = tCond, fx = fx,
                    )
                    engine.nativeSetTrackGain(i, gain)
                    engine.nativeSetTrackPan(i, pan)
                    engine.nativeSetTrackMute(i, muted)
                    engine.nativeSetTrackSolo(i, solo)
                    pushFxToEngine(engine, i, fx)
                    if (i < 6) {
                        engine.nativeSetLayerCrop(i, clipS, clipE)
                        engine.nativeSetLayerTapeMode(i, spMode, rev)
                        engine.nativeSetLayerNudgeMs(i, nudge)
                        engine.nativeSetLayerTriggerCondition(i, tCond.code)
                    }
                }
            }

            for (l in 0 until 6) {
                val wavFile = File(dir, "layer_${l}.wav")
                if (wavFile.exists()) {
                    engine.nativeLoadLayerWav(l, wavFile.absolutePath, baseTracks[l].recordedBars, bpm)
                } else {
                    engine.nativeClearLayer(l)
                }
            }

            val drumO = root.optJSONObject("drums")
            val drumEnabled = drumO?.optBoolean("enabled", false) ?: false
            val kit = runCatching {
                AbeDrumKit.valueOf(drumO?.optString("kit", "SYNTH_808") ?: "SYNTH_808")
            }.getOrDefault(AbeDrumKit.SYNTH_808)
            val kitNames = engine.loadAbeDrumKit(context, kit).getOrDefault(List(6) { null })
            engine.nativeSetDrumEnabled(drumEnabled)
            val drumPatterns = List(6) { pad ->
                List(16) { st ->
                    val v = drumO?.optJSONArray("patterns")?.optJSONArray(pad)?.optBoolean(st, false) ?: false
                    engine.nativeSetDrumStep(pad, st, v)
                    v
                }
            }

            val synO = root.optJSONObject("synth")
            val synEnabled = synO?.optBoolean("enabled", false) ?: false
            val synWave = synO?.optDouble("waveMix", 0.35)?.toFloat() ?: 0.35f
            val synCut = synO?.optDouble("cutoff", 0.72)?.toFloat() ?: 0.72f
            val synDec = synO?.optDouble("decay", 0.45)?.toFloat() ?: 0.45f
            val synDrv = synO?.optDouble("drive", 0.15)?.toFloat() ?: 0.15f
            val synScale = runCatching {
                SynthScale.valueOf(synO?.optString("scale", "MINOR") ?: "MINOR")
            }.getOrDefault(SynthScale.MINOR)
            val synRoot = synO?.optInt("rootMidi", 48) ?: 48

            engine.nativeSetSynthEnabled(synEnabled)
            engine.nativeSetSynthParam(0, synWave)
            engine.nativeSetSynthParam(1, synCut)
            engine.nativeSetSynthParam(2, synDec)
            engine.nativeSetSynthParam(3, synDrv)
            val synthSeq = List(16) { st ->
                val n = synO?.optJSONArray("seqNotes")?.optInt(st, -1) ?: -1
                engine.nativeSetSynthSeqStep(st, n)
                n
            }

            val arrClips = mutableListOf<ArrangeClipUi>()
            val arrJson = root.optJSONArray("arrangeClips")
            if (arrJson != null) {
                for (i in 0 until arrJson.length()) {
                    val o = arrJson.getJSONObject(i)
                    arrClips += ArrangeClipUi(
                        id = System.nanoTime() + i,
                        trackIdx = o.optInt("trackIdx", 0),
                        startBar = o.optInt("startBar", 0),
                        trimStartBars = o.optInt("trimStartBars", 0),
                        lengthBars = o.optInt("lengthBars", 4),
                        gain = o.optDouble("gain", 1.0).toFloat(),
                    )
                }
            }
            engine.pushArrangeClips(arrClips, arrTotalBars)

            Result.success(
                currentState.copy(
                    projectName = name,
                    bpm = bpm,
                    loopBars = loopBars,
                    freeLength = freeLength,
                    timeSig = timeSig,
                    countInBars = countInBars,
                    metronomeEnabled = metronome,
                    metronomeVolume = metroVol,
                    clickStyle = clickStyle,
                    accentBeat1 = accent,
                    swing = swing,
                    selectedLayerCount = layerCount,
                    tracks = baseTracks,
                    drums = DrumUiState(enabled = drumEnabled, activeKit = kit, patterns = drumPatterns, customSampleNames = kitNames),
                    synth = SynthUiState(
                        enabled = synEnabled,
                        waveMix = synWave,
                        cutoff = synCut,
                        decay = synDec,
                        drive = synDrv,
                        scale = synScale,
                        rootMidi = synRoot,
                        seqNotes = synthSeq,
                    ),
                    arrangeTotalBars = arrTotalBars,
                    arrangeClips = arrClips,
                    savedProjects = listProjects(),
                    statusMessage = "Loaded \"$name\"",
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteProject(slug: String): Boolean {
        val dir = File(projectsRoot, slug)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    companion object {
        fun fxToJson(fx: FxRackUiState): JSONObject = JSONObject().apply {
            put("eqLowDb", fx.eqLowDb.toDouble())
            put("eqMidDb", fx.eqMidDb.toDouble())
            put("eqHighDb", fx.eqHighDb.toDouble())
            put("filterCutoff", fx.filterCutoff.toDouble())
            put("filterReso", fx.filterReso.toDouble())
            put("ampMode", fx.ampMode)
            put("drive", fx.drive.toDouble())
            put("comp", fx.comp.toDouble())
            put("chorusMix", fx.chorusMix.toDouble())
            put("phaserMix", fx.phaserMix.toDouble())
            put("delayMix", fx.delayMix.toDouble())
            put("delayFeedback", fx.delayFeedback.toDouble())
            put("delayDiv", fx.delayDiv)
            put("reverbMix", fx.reverbMix.toDouble())
            put("reverbSize", fx.reverbSize.toDouble())
            put("noiseGate", fx.noiseGate.toDouble())
            put("octaveMix", fx.octaveMix.toDouble())
        }

        fun fxFromJson(o: JSONObject?): FxRackUiState {
            if (o == null) return FxRackUiState()
            return FxRackUiState(
                eqLowDb = o.optDouble("eqLowDb", 0.0).toFloat(),
                eqMidDb = o.optDouble("eqMidDb", 0.0).toFloat(),
                eqHighDb = o.optDouble("eqHighDb", 0.0).toFloat(),
                filterCutoff = o.optDouble("filterCutoff", 1.0).toFloat(),
                filterReso = o.optDouble("filterReso", 0.08).toFloat(),
                ampMode = o.optInt("ampMode", 0),
                drive = o.optDouble("drive", 0.0).toFloat(),
                comp = o.optDouble("comp", 0.0).toFloat(),
                chorusMix = o.optDouble("chorusMix", 0.0).toFloat(),
                phaserMix = o.optDouble("phaserMix", 0.0).toFloat(),
                delayMix = o.optDouble("delayMix", 0.0).toFloat(),
                delayFeedback = o.optDouble("delayFeedback", 0.35).toFloat(),
                delayDiv = o.optInt("delayDiv", 1),
                reverbMix = o.optDouble("reverbMix", 0.0).toFloat(),
                reverbSize = o.optDouble("reverbSize", 0.55).toFloat(),
                noiseGate = o.optDouble("noiseGate", 0.0).toFloat(),
                octaveMix = o.optDouble("octaveMix", 0.0).toFloat(),
            )
        }

        fun pushFxToEngine(engine: NativeEngine, trackIdx: Int, fx: FxRackUiState) {
            engine.nativeSetTrackFx(trackIdx, 0, fx.eqLowDb)
            engine.nativeSetTrackFx(trackIdx, 1, fx.eqMidDb)
            engine.nativeSetTrackFx(trackIdx, 2, fx.eqHighDb)
            engine.nativeSetTrackFx(trackIdx, 3, fx.filterCutoff)
            engine.nativeSetTrackFx(trackIdx, 4, fx.filterReso)
            engine.nativeSetTrackFx(trackIdx, 5, fx.ampMode.toFloat())
            engine.nativeSetTrackFx(trackIdx, 6, fx.drive)
            engine.nativeSetTrackFx(trackIdx, 7, fx.comp)
            engine.nativeSetTrackFx(trackIdx, 8, fx.chorusMix)
            engine.nativeSetTrackFx(trackIdx, 9, fx.phaserMix)
            engine.nativeSetTrackFx(trackIdx, 10, fx.delayMix)
            engine.nativeSetTrackFx(trackIdx, 11, fx.delayFeedback)
            engine.nativeSetTrackFx(trackIdx, 12, fx.delayDiv.toFloat())
            engine.nativeSetTrackFx(trackIdx, 13, fx.reverbMix)
            engine.nativeSetTrackFx(trackIdx, 14, fx.reverbSize)
            engine.nativeSetTrackFx(trackIdx, 15, fx.noiseGate)
            engine.nativeSetTrackFx(trackIdx, 16, fx.octaveMix)
        }
    }
}
