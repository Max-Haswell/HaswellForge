package net.minecraftforge.common.network;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.network.ForgeMessage.DimensionRegisterMessage;
import org.apache.logging.log4j.Level;
import cpw.mods.fml.common.FMLLog;

public class DimensionMessageHandler extends SimpleChannelInboundHandler<ForgeMessage.DimensionRegisterMessage>{
    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DimensionRegisterMessage msg) throws Exception
    {
        if (!DimensionManager.isDimensionRegistered(msg.dimensionId))
        {
            try
            {
                DimensionManager.registerDimension(msg.dimensionId, msg.providerId);
            }
            catch (IllegalArgumentException e)
            {
                FMLLog.log(Level.ERROR, e, "Server sent a dimension registration for dimension %d with unknown provider type %d - ignoring", msg.dimensionId, msg.providerId);
            }
        }
    }
    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception
    {
        FMLLog.log(Level.ERROR, cause, "DimensionMessageHandler exception");
        super.exceptionCaught(ctx, cause);
    }

}
