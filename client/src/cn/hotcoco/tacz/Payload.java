package cn.hotcoco.tacz;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

record Payload(byte[] bytes) implements CustomPacketPayload {
    static final Type<Payload> ID = new Type<>(net.minecraft.resources.Identifier.parse(Wire.CHANNEL));
    static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeBytes(payload.bytes), buffer -> {
                int n = buffer.readableBytes();
                if (n > Wire.MAX) { buffer.skipBytes(n); return new Payload(new byte[0]); }
                byte[] bytes = new byte[n];
                buffer.readBytes(bytes);
                return new Payload(bytes);
            });

    @Override public Type<Payload> type() { return ID; }
}
