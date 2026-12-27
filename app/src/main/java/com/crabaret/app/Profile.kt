package com.crabaret.app

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import org.json.JSONArray
import org.json.JSONObject

/** Tells the server what this phone can play by itself, so that nothing is converted without need */
object Profile {
    private val video = mapOf("h264" to "video/avc", "hevc" to "video/hevc", "av1" to "video/av01", "vp9" to "video/x-vnd.on2.vp9", "vp8" to "video/x-vnd.on2.vp8", "mpeg4" to "video/mp4v-es", "mpeg2video" to "video/mpeg2")
    private val audio = mapOf("aac" to "audio/mp4a-latm", "mp3" to "audio/mpeg", "opus" to "audio/opus", "vorbis" to "audio/vorbis", "flac" to "audio/flac", "ac3" to "audio/ac3", "eac3" to "audio/eac3", "dts" to "audio/vnd.dts", "truehd" to "audio/true-hd", "alac" to "audio/alac")
    // Profiles with 10 bits a colour
    private val deep = mapOf("h264" to setOf(CodecProfileLevel.AVCProfileHigh10), "hevc" to setOf(CodecProfileLevel.HEVCProfileMain10, CodecProfileLevel.HEVCProfileMain10HDR10), "vp9" to setOf(CodecProfileLevel.VP9Profile2, CodecProfileLevel.VP9Profile2HDR), "av1" to setOf(CodecProfileLevel.AV1ProfileMain10, CodecProfileLevel.AV1ProfileMain10HDR10))

    private val made: JSONObject by lazy {
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        fun of(mime: String) = all.filter { c -> c.supportedTypes.any { it.equals(mime, true) } }.map { it.getCapabilitiesForType(mime) }
        val v = video.mapValues { of(it.value) }.filterValues { it.isNotEmpty() }
        val a = audio.filterValues { of(it).isNotEmpty() }.keys.toList() + "pcm"
        fun rule(what: String, how: String, value: String) = JSONObject().put("Condition", how).put("Property", what).put("Value", value).put("IsRequired", false)
        val limits = JSONArray()
        v.forEach { (name, caps) ->
            val rules = JSONArray(); val sizes = caps.mapNotNull { it.videoCapabilities }
            // The longer side, whichever way the film is turned
            val side = sizes.maxOfOrNull { maxOf(it.supportedWidths.upper, it.supportedHeights.upper) } ?: 0
            if (side > 0) { rules.put(rule("Width", "LessThanEqual", "$side")); rules.put(rule("Height", "LessThanEqual", "$side")) }
            if (caps.none { c -> c.profileLevels.any { it.profile in deep[name].orEmpty() } }) rules.put(rule("VideoBitDepth", "LessThanEqual", "8"))
            limits.put(JSONObject().put("Type", "Video").put("Codec", name).put("Conditions", rules))
        }
        val pictures = v.keys.joinToString(","); val sound = a.joinToString(",")
        fun pieces(container: String, codecs: List<String>) = JSONObject().put("Type", "Video").put("Protocol", "hls").put("Context", "Streaming").put("Container", container).put("VideoCodec", codecs.filter { it in v }.joinToString(",")).put("AudioCodec", listOf("aac", "mp3", "ac3", "eac3").filter { it in a }.joinToString(",")).put("MaxAudioChannels", "6").put("MinSegments", 1).put("BreakOnNonKeyFrames", true)
        JSONObject().put("Name", "Crabaret").put("MaxStreamingBitrate", 200_000_000).put("MaxStaticBitrate", 200_000_000)
            .put("DirectPlayProfiles", JSONArray().put(JSONObject().put("Type", "Video").put("Container", "mp4,m4v,mov,mkv,webm,ts,m2ts,avi,3gp").put("VideoCodec", pictures).put("AudioCodec", sound)))
            .put("TranscodingProfiles", JSONArray().put(pieces("ts", listOf("h264", "hevc"))).put(pieces("mp4", listOf("h264", "hevc", "av1", "vp9"))))
            .put("CodecProfiles", limits).put("ContainerProfiles", JSONArray())
            .put("SubtitleProfiles", JSONArray().put(JSONObject().put("Format", "vtt").put("Method", "External"))
                // Subtitles that are pictures (Blu-ray, DVD) are read from the film itself
                .put(JSONObject().put("Format", "pgssub").put("Method", "Embed")).put(JSONObject().put("Format", "dvdsub").put("Method", "Embed")))
    }
    fun get() = made
}
