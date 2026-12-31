package cpw.mods.fml.common.network.handshake;

import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;

public class HandshakeInjector extends ChannelOutboundHandlerAdapter {

    private NetworkDispatcher dispatcher;
    public HandshakeInjector(NetworkDispatcher networkDispatcher)
    {
        this.dispatcher = networkDispatcher;
    }
    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception
    {
        if (msg instanceof FMLProxyPacket)
        {
            this.dispatcher.sendProxy((FMLProxyPacket) msg);
            promise.setSuccess();
        }
        else
        {
            // Not ours: pass through instead of dropping the message and leaking the promise
            ctx.write(msg, promise);
        }
    }
}
