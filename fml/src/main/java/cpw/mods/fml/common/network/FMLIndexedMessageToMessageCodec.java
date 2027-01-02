package cpw.mods.fml.common.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandler.Sharable;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageCodec;
import io.netty.util.AttributeKey;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.logging.log4j.Level;

import com.google.common.base.Preconditions;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;

@Sharable
public abstract class FMLIndexedMessageToMessageCodec<A> extends MessageToMessageCodec<FMLProxyPacket, A> {
    private Map<Byte, Class<? extends A>> discriminators = new ConcurrentHashMap<Byte, Class<? extends A>>();
    private Map<Class<? extends A>, Byte> types = new ConcurrentHashMap<Class<? extends A>, Byte>();

    /**
     * Make this accessible to subclasses
     */

    public static final AttributeKey<ThreadLocal<WeakReference<FMLProxyPacket>>> INBOUNDPACKETTRACKER = new AttributeKey<ThreadLocal<WeakReference<FMLProxyPacket>>>("fml:inboundpacket");

    @Override
    public void handlerAdded(ChannelHandlerContext ctx) throws Exception
    {
        super.handlerAdded(ctx);
        ctx.attr(INBOUNDPACKETTRACKER).set(new ThreadLocal<WeakReference<FMLProxyPacket>>());
    }

    public FMLIndexedMessageToMessageCodec<A> addDiscriminator(int discriminator, Class<? extends A> type)
    {
        Preconditions.checkArgument(type != null, "Message type must not be null");
        Preconditions.checkArgument(discriminator >= 0 && discriminator <= 255,
            "Discriminator %s is out of range (0-255) for message %s", discriminator, type);
        Preconditions.checkArgument(!types.containsKey(type),
            "Class %s is already registered with discriminator %s", type, types.get(type));
        Class<? extends A> existing = discriminators.get((byte)discriminator);
        Preconditions.checkArgument(existing == null,
            "Discriminator %s is already registered for %s, cannot register %s", discriminator, existing, type);
        discriminators.put((byte)discriminator, type);
        types.put(type, (byte)discriminator);
        return this;
    }

    public abstract void encodeInto(ChannelHandlerContext ctx, A msg, ByteBuf target) throws Exception;
    @Override
    protected final void encode(ChannelHandlerContext ctx, A msg, List<Object> out) throws Exception
    {
        ByteBuf buffer = Unpooled.buffer();
        try
        {
            @SuppressWarnings("unchecked") // Stupid unnecessary cast I can't seem to kill
            Class<? extends A> clazz = (Class<? extends A>) msg.getClass();
            Byte discriminatorBoxed = types.get(clazz);
            if (discriminatorBoxed == null)
            {
                throw new IllegalArgumentException("Class " + clazz + " is not registered as a message type on this channel");
            }
            byte discriminator = discriminatorBoxed.byteValue();
            buffer.writeByte(discriminator);
            encodeInto(ctx, msg, buffer);
            FMLProxyPacket proxy = new FMLProxyPacket(buffer.copy(), ctx.channel().attr(NetworkRegistry.FML_CHANNEL).get());
            ThreadLocal<WeakReference<FMLProxyPacket>> tracker = ctx.attr(INBOUNDPACKETTRACKER).get();
            WeakReference<FMLProxyPacket> ref = tracker == null ? null : tracker.get();
            FMLProxyPacket old = ref == null ? null : ref.get();
            if (old != null)
            {
                proxy.setDispatcher(old.getDispatcher());
            }
            out.add(proxy);
        }
        finally
        {
            // The proxy packet owns a copy of the encoded bytes; release the scratch
            // buffer on every path (including encode failures) instead of leaking it.
            buffer.release();
        }
    }

    public abstract void decodeInto(ChannelHandlerContext ctx, ByteBuf source, A msg);

    @Override
    protected final void decode(ChannelHandlerContext ctx, FMLProxyPacket msg, List<Object> out) throws Exception
    {
        testMessageValidity(msg);
        ByteBuf payload = msg.payload();
        if (payload.readableBytes() < 1)
        {
            throw new IllegalArgumentException("Empty payload received on channel " + msg.channel());
        }
        byte discriminator = payload.readByte();
        Class<? extends A> clazz = discriminators.get(discriminator);
        if(clazz == null)
        {
            throw new IllegalArgumentException("Undefined message for discriminator " + discriminator + " in channel " + msg.channel());
        }
        A newMsg = clazz.newInstance();
        ctx.attr(INBOUNDPACKETTRACKER).get().set(new WeakReference<FMLProxyPacket>(msg));
        decodeInto(ctx, payload.slice(), newMsg);
        out.add(newMsg);
    }

    /**
     * Called to verify the message received. This can be used to hard disconnect in case of an unexpected packet,
     * say due to a weird protocol mismatch. Use with caution.
     * @param msg
     */
    protected void testMessageValidity(FMLProxyPacket msg)
    {
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception
    {
        FMLLog.log(Level.ERROR, cause, "FMLIndexedMessageCodec exception caught");
        super.exceptionCaught(ctx, cause);
    }
}
