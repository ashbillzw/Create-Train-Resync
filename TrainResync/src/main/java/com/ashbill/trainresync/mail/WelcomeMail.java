package com.ashbill.trainresync.mail;

import cat.jiu.core.util.element.Text;
import cat.jiu.email.element.Email;
import cat.jiu.email.element.EmailSenderGroup;
import cat.jiu.email.element.Inbox;
import com.ashbill.trainresync.sponsorship.ServerGuide;
import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import vazkii.patchouli.api.PatchouliAPI;

public final class WelcomeMail {
    private static final String NEW = """
            欢迎加入新島鉃道！请按回车键或者点击邮件下方的按钮，领取新手礼包！包含一点基础物资，还有 500 元启动资金。有问题可以在交流群（549428882）中咨询群友或腐竹。那么，玩得开心！

            —— AshBill""";
    private static final String RETURNING = """
            新島鉃道 v1.6，绝赞更新！！各位久等了喵，，，写这封信主要是想试试新加的邮箱好不好用（

            v1.6 加了列车自定义报站、开关门、VVVF，还有、、、美团外卖（？
            还有 TTS、上传音频刻唱片，超级炼药锅，等等各种功能，以及你正在看的这个邮箱。
            具体玩法可以用 /教程 指令领取教程书参考喵。顺便做了个专门的反馈页面，在游戏菜单和网站上方，遇到 bug 或者有什么建议都可以提！

            顺带一提，系统邮件是支持附件的喵。按回车领取！
            玩得开心！

            —— AshBill""";

    public static boolean deliver(ServerPlayer player, boolean returning) {
        try {
            if (!returning && !ModList.get().isLoaded("patchouli")) return false;
            List<ItemStack> items = returning
                    ? List.of(stack("netmusic:computer", 1), stack("netmusic:music_cd", 1), new ItemStack(Items.CAULDRON))
                    : List.of(PatchouliAPI.get().getBookStack(ServerGuide.BOOK), new ItemStack(Items.IRON_INGOT, 32),
                            new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.BREAD, 32),
                            stack("numismatics:sprocket", 28), stack("numismatics:spur", 52));
            if (items.stream().anyMatch(ItemStack::isEmpty)) {
                LogUtils.getLogger().error("Missing welcome attachment for {}", player.getUUID());
                return false;
            }
            String title = returning ? "新島鉃道 v1.6，绝赞更新！！" : "欢迎加入新島鉃道！";
            var letter = new Email(new Text(title), new Text("AshBill")).setCreateTimeToNow();
            for (String line : (returning ? RETURNING : NEW).split("\n")) letter.addMessage(line);
            letter.addItems(items);
            return PlayerMail.save(player, player.getUUID(), letter, EmailSenderGroup.SYSTEM);
        } catch (RuntimeException ex) {
            LogUtils.getLogger().error("Welcome mail failed for {}", player.getUUID(), ex);
            return false;
        }
    }

    // Inbox saves immediately. The UUID receipt in the world may lag behind after a crash.
    static boolean alreadyDelivered(Inbox inbox, Email letter) {
        for (long id : inbox.getEmailIDs()) {
            var previous = inbox.getEmail(id);
            if (previous.hasAttachments() && previous.getSender().getText().equals(letter.getSender().getText())
                    && previous.getTitle().getText().equals(letter.getTitle().getText())) return true;
        }
        return false;
    }

    private static ItemStack stack(String name, int count) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(name));
        return item == null ? ItemStack.EMPTY : new ItemStack(item, count);
    }
}
