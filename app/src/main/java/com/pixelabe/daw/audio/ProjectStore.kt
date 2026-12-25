package com.pixelabe.daw.audio

import android.content.Context
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.DrumUiState
import com.pixelabe.daw.model.FxRackUiState
import com.pixelabe.daw.model.ProjectSummary
import com.pixelabe.daw.model.SongBlockUi
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.SynthUiState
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

    private fun slugify(name: String): String =
        name.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "session" }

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
            val cleanName = state.projectName.trim().ifBlank { "Untitled Session" }
            val dir = File(projectsRoot, slugify(cleanName)).apply { mkdirs() }

            // Save recorded audio loop clips
            for (t in 0 until 4) {
                for (sc in 0 until 4) {
                    val wavFile = File(dir, "clip_t${t}_s${sc}.wav")
                    val clip = state.tracks[t].clips[sc]
                    if (clip.state != ClipState.EMPTY) {
                        engine.nativeSaveClipWav(t, sc, wavFile.absolutePath)
                    } else if (wavFile.exists()) {
                        wavFile.delete()
                    }
                }
            }

            // Save linear overdub if present
            val linFile = File(dir, "linear.wav")
            if (state.linearState != ClipState.EMPTY) {
                engine.nativeSaveLinearWav(linFile.absolutePath)
            } else if (linFile.exists()) {
                linFile.delete()
            }

            val root = JSONObject().apply {
                put("version", 2)
                put("name", cleanName)
                put("bpm", state.bpm.toDouble())
                put("loopBars", state.loopBars)
                put("activeScene", state.activeScene)
                put("metronome", state.metronomeEnabled)
                put("inputGain", state.inputGain.toDouble())
                put("latencyCompMs", state.latencyCompMs.toDouble())

                // Tracks + FX
                val tracksArr = JSONArray()
                state.tracks.forEach { tr ->
                    val fxObj = JSONObject().apply {
                        put("eqLowDb", tr.fx.eqLowDb.toDouble())
                        put("eqMidDb", tr.fx.eqMidDb.toDouble())
                        put("eqHighDb", tr.fx.eqHighDb.toDouble())
                        put("filterCutoff", tr.fx.filterCutoff.toDouble())
                        put("filterReso", tr.fx.filterReso.toDouble())
                        put("drive", tr.fx.drive.toDouble())
                        put("comp", tr.fx.comp.toDouble())
                        put("delayMix", tr.fx.delayMix.toDouble())
                        put("delayFeedback", tr.fx.delayFeedback.toDouble())
                        put("delayDiv", tr.fx.delayDiv)
                        put("reverbMix", tr.fx.reverbMix.toDouble())
                        put("reverbSize", tr.fx.reverbSize.toDouble())
                    }
                    tracksArr.put(JSONObject().apply {
                        put("gain", tr.gain.toDouble())
                        put("pan", tr.pan.toDouble())
                        put("muted", tr.muted)
                        put("solo", tr.solo)
                        put("fx", fxObj)
                    })
                }
                put("tracks", tracksArr)

                // Drums
                val drumObj = JSONObject().apply {
                    put("enabled", state.drums.enabled)
                    val scenesArr = JSONArray()
                    state.drums.patterns.forEach { sc ->
                        val padsArr = JSONArray()
                        sc.forEach { padSteps ->
                            val stArr = JSONArray()
                            padSteps.forEach { stArr.put(it) }
                            padsArr.put(stArr)
                        }
                        scenesArr.put(padsArr)
                    }
                    put("patterns", scenesArr)
                }
                put("drums", drumObj)

                // Synth
                val synthObj = JSONObject().apply {
                    put("enabled", state.synth.enabled)
                    put("waveMix", state.synth.waveMix.toDouble())
                    put("cutoff", state.synth.cutoff.toDouble())
                    put("decay", state.synth.decay.toDouble())
                    put("drive", state.synth.drive.toDouble())
                    put("scale", state.synth.scale.name)
                    put("rootMidi", state.synth.rootMidi)
                    val seqArr = JSONArray()
                    state.synth.seqNotes.forEach { sc ->
                        val stArr = JSONArray()
                        sc.forEach { stArr.put(it) }
                        seqArr.put(stArr)
                    }
                    put("seqNotes", seqArr)
                }
                put("synth", synthObj)

                // Song arrangement blocks
                val blocksArr = JSONArray()
                state.songBlocks.forEach { b ->
                    blocksArr.put(JSONObject().apply {
                        put("scene", b.scene)
                        put("bars", b.bars)
                    })
                }
                put("songBlocks", blocksArr)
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
            val bpm = root.optDouble("bpm", 115.0).toFloat().coerceIn(40f, 220f)
            val loopBars = root.optInt("loopBars", 4).coerceIn(1, 8)
            val activeScene = root.optInt("activeScene", 0).coerceIn(0, 3)
            val metronome = root.optBoolean("metronome", true)
            val inputGain = root.optDouble("inputGain", 2.0).toFloat()
            val latencyCompMs = root.optDouble("latencyCompMs", 20.0).toFloat()

            engine.nativeSetBpm(bpm)
            engine.nativeSetLoopBars(loopBars)
            engine.nativeSetActiveScene(activeScene)
            engine.nativeSetMetronome(metronome)
            engine.nativeSetInputGain(inputGain)
            engine.nativeSetLatencyCompMs(latencyCompMs)

            // Reload audio clips
            for (t in 0 until 4) {
                for (sc in 0 until 4) {
                    val wavFile = File(dir, "clip_t${t}_s${sc}.wav")
                    if (wavFile.exists()) {
                        engine.nativeLoadClipWav(t, sc, wavFile.absolutePath)
                    } else {
                        engine.nativeClearClip(t, sc)
                    }
                }
            }
            val linFile = File(dir, "linear.wav")
            if (linFile.exists()) {
                engine.nativeLoadLinearWav(linFile.absolutePath)
            } else {
                engine.nativeClearLinear()
            }

            // Tracks + FX
            val baseTracks = defaultTracks().toMutableList()
            val tracksArr = root.optJSONArray("tracks")
            if (tracksArr != null) {
                for (i in 0 until minOf(tracksArr.length(), baseTracks.size)) {
                    val o = tracksArr.getJSONObject(i)
                    val fxO = o.optJSONObject("fx")
                    val fx = if (fxO != null) {
                        FxRackUiState(
                            eqLowDb = fxO.optDouble("eqLowDb", 0.0).toFloat(),
                            eqMidDb = fxO.optDouble("eqMidDb", 0.0).toFloat(),
                            eqHighDb = fxO.optDouble("eqHighDb", 0.0).toFloat(),
                            filterCutoff = fxO.optDouble("filterCutoff", 1.0).toFloat(),
                            filterReso = fxO.optDouble("filterReso", 0.08).toFloat(),
                            drive = fxO.optDouble("drive", 0.0).toFloat(),
                            comp = fxO.optDouble("comp", 0.0).toFloat(),
                            delayMix = fxO.optDouble("delayMix", 0.0).toFloat(),
                            delayFeedback = fxO.optDouble("delayFeedback", 0.35).toFloat(),
                            delayDiv = fxO.optInt("delayDiv", 1),
                            reverbMix = fxO.optDouble("reverbMix", 0.0).toFloat(),
                            reverbSize = fxO.optDouble("reverbSize", 0.55).toFloat(),
                        )
                    } else FxRackUiState()

                    val gain = o.optDouble("gain", 0.85).toFloat()
                    val pan = o.optDouble("pan", 0.0).toFloat()
                    val muted = o.optBoolean("muted", false)
                    val solo = o.optBoolean("solo", false)
                    baseTracks[i] = baseTracks[i].copy(
                        gain = gain, pan = pan, muted = muted, solo = solo, fx = fx
                    )

                    engine.nativeSetTrackGain(i, gain)
                    engine.nativeSetTrackPan(i, pan)
                    engine.nativeSetTrackMute(i, muted)
                    engine.nativeSetTrackSolo(i, solo)
                    pushFxToEngine(engine, i, fx)
                }
            }

            // Drums
            val drumO = root.optJSONObject("drums")
            val drumEnabled = drumO?.optBoolean("enabled", false) ?: false
            engine.nativeSetDrumEnabled(drumEnabled)
            val drumPatterns = MutableList(4) { sc ->
                MutableList(6) { pad ->
                    MutableList(16) { st ->
                        val v = drumO?.optJSONArray("patterns")
                            ?.optJSONArray(sc)
                            ?.optJSONArray(pad)
                            ?.optBoolean(st, false) ?: false
                        engine.nativeSetDrumStep(sc, pad, st, v)
                        v
                    }.toList()
                }.toList()
            }.toList()

            // Synth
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

            val synthSeq = MutableList(4) { sc ->
                MutableList(16) { st ->
                    val note = synO?.optJSONArray("seqNotes")
                        ?.optJSONArray(sc)
                        ?.optInt(st, -1) ?: -1
                    engine.nativeSetSynthSeqStep(sc, st, note)
                    note
                }.toList()
            }.toList()

            // Song blocks
            val blocks = mutableListOf<SongBlockUi>()
            val blocksArr = root.optJSONArray("songBlocks")
            if (blocksArr != null && blocksArr.length() > 0) {
                for (i in 0 until blocksArr.length()) {
                    val bo = blocksArr.getJSONObject(i)
                    blocks += SongBlockUi(
                        id = System.nanoTime() + i,
                        scene = bo.optInt("scene", 0).coerceIn(0, 3),
                        bars = bo.optInt("bars", 4).coerceIn(1, 16),
                    )
                }
            } else {
                blocks += SongBlockUi(1L, 0, 4)
            }
            engine.pushSongBlocks(blocks)

            val loadedState = currentState.copy(
                projectName = name,
                bpm = bpm,
                loopBars = loopBars,
                activeScene = activeScene,
                metronomeEnabled = metronome,
                inputGain = inputGain,
                latencyCompMs = latencyCompMs,
                tracks = baseTracks,
                drums = DrumUiState(enabled = drumEnabled, patterns = drumPatterns),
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
                songBlocks = blocks,
                linearPeaks = engine.nativeGetLinearPeaks().toList(),
                savedProjects = listProjects(),
                statusMessage = "Loaded \"$name\"",
            )
            Result.success(loadedState)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteProject(slug: String): Boolean {
        val dir = File(projectsRoot, slug)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    companion object {
        fun pushFxToEngine(engine: NativeEngine, trackIdx: Int, fx: FxRackUiState) {
            engine.nativeSetTrackFx(trackIdx, 0, fx.eqLowDb)
            engine.nativeSetTrackFx(trackIdx, 1, fx.eqMidDb)
            engine.nativeSetTrackFx(trackIdx, 2, fx.eqHighDb)
            engine.nativeSetTrackFx(trackIdx, 3, fx.filterCutoff)
            engine.nativeSetTrackFx(trackIdx, 4, fx.filterReso)
            engine.nativeSetTrackFx(trackIdx, 5, fx.drive)
            engine.nativeSetTrackFx(trackIdx, 6, fx.comp)
            engine.nativeSetTrackFx(trackIdx, 7, fx.delayMix)
            engine.nativeSetTrackFx(trackIdx, 8, fx.delayFeedback)
            engine.nativeSetTrackFx(trackIdx, 9, fx.delayDiv.toFloat())
            engine.nativeSetTrackFx(trackIdx, 10, fx.reverbMix)
            engine.nativeSetTrackFx(trackIdx, 11, fx.reverbSize)
        }
    }
}
