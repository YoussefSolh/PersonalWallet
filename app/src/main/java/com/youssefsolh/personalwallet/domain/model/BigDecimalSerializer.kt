package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.parseOutsideNumber
import com.youssefsolh.personalwallet.domain.util.requireStorable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.math.BigDecimal

/** Writes numbers as text, so that no digit is lost, and only ones that it would read again. */
object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BigDecimal) {
        encoder.encodeString(value.requireStorable().toString())
    }

    override fun deserialize(decoder: Decoder): BigDecimal {
        return parseOutsideNumber(decoder.decodeString())
    }
}
