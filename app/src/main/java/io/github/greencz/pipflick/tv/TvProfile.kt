package io.github.greencz.pipflick.tv

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import org.jellyfin.mobile.player.deviceprofile.DeviceCodec
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.sdk.model.api.CodecProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.ProfileCondition
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue

/** What this TV plays as it is. The server converts everything else. */
class TvProfile(private val builder: DeviceProfileBuilder) {
    private class Limits(val width: Int, val height: Int)

    fun get(): DeviceProfile {
        val known = builder.getDeviceProfile()
        val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        val hasDolbyVision = decoders.any { MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION in it.supportedTypes }
        return known.copy(
            directPlayProfiles = known.directPlayProfiles.filter { it.type == DlnaProfileType.VIDEO },
            transcodingProfiles = known.transcodingProfiles.filter { it.type == DlnaProfileType.VIDEO },
            codecProfiles = known.codecProfiles + getLimits(decoders).map { (codec, limits) -> toProfile(codec, limits) } +
                listOfNotNull(if (hasDolbyVision) null else withoutDolbyVision),
        )
    }

    /** The biggest picture each kind of film may have here. A TV with 1080 lines often has no way to open one in 4K. */
    private fun getLimits(decoders: List<MediaCodecInfo>): Map<String, Limits> {
        val all = mutableMapOf<String, Limits>()
        for (decoder in decoders) {
            for (type in decoder.supportedTypes) {
                val capabilities = decoder.getCapabilitiesForType(type)
                val name = (DeviceCodec.from(capabilities) as? DeviceCodec.Video)?.name ?: continue
                val video = capabilities.videoCapabilities ?: continue
                val old = all[name]
                all[name] = Limits(
                    maxOf(old?.width ?: 0, video.supportedWidths.upper),
                    maxOf(old?.height ?: 0, video.supportedHeights.upper),
                )
            }
        }
        return all
    }

    private fun toProfile(codec: String, limits: Limits) = CodecProfile(
        type = CodecType.VIDEO,
        codec = codec,
        applyConditions = emptyList(),
        conditions = listOf(
            atMost(ProfileConditionValue.WIDTH, limits.width),
            atMost(ProfileConditionValue.HEIGHT, limits.height),
        ),
    )

    private fun atMost(property: ProfileConditionValue, value: Int) = ProfileCondition(
        condition = ProfileConditionType.LESS_THAN_EQUAL,
        property = property,
        value = value.toString(),
        isRequired = false,
    )

    private companion object {
        /** Dolby Vision without a picture for other TVs in it comes out green and purple there. */
        val withoutDolbyVision = CodecProfile(
            type = CodecType.VIDEO,
            codec = "hevc",
            applyConditions = emptyList(),
            conditions = listOf(
                ProfileCondition(
                    condition = ProfileConditionType.NOT_EQUALS,
                    property = ProfileConditionValue.VIDEO_RANGE_TYPE,
                    value = "DOVI",
                    isRequired = false,
                ),
            ),
        )
    }
}
