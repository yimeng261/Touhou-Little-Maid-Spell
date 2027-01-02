package com.github.yimeng261.maidspell.event;

import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDate;
import java.time.Month;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 节日祝福管理器
 * 负责检测节日日期并向玩家发送祝福消息
 */
public class FestivalGreetingManager {

    /**
     * 2026-2050 年农历正月初一对应的公历日期表（按东八区农历历法）。
     * 初二/初三/元宵节分别基于当年正月初一偏移 +1/+2/+14 天计算，
     * 避免跨年后仍使用 2026 年固定公历日期导致节日错位。
     */
    private static final Map<Integer, LocalDate> LUNAR_NEW_YEAR_DATES = Map.ofEntries(
        Map.entry(2026, LocalDate.of(2026, Month.FEBRUARY, 17)),
        Map.entry(2027, LocalDate.of(2027, Month.FEBRUARY, 6)),
        Map.entry(2028, LocalDate.of(2028, Month.JANUARY, 26)),
        Map.entry(2029, LocalDate.of(2029, Month.FEBRUARY, 13)),
        Map.entry(2030, LocalDate.of(2030, Month.FEBRUARY, 3)),
        Map.entry(2031, LocalDate.of(2031, Month.JANUARY, 23)),
        Map.entry(2032, LocalDate.of(2032, Month.FEBRUARY, 11)),
        Map.entry(2033, LocalDate.of(2033, Month.JANUARY, 31)),
        Map.entry(2034, LocalDate.of(2034, Month.FEBRUARY, 19)),
        Map.entry(2035, LocalDate.of(2035, Month.FEBRUARY, 8)),
        Map.entry(2036, LocalDate.of(2036, Month.JANUARY, 28)),
        Map.entry(2037, LocalDate.of(2037, Month.FEBRUARY, 15)),
        Map.entry(2038, LocalDate.of(2038, Month.FEBRUARY, 4)),
        Map.entry(2039, LocalDate.of(2039, Month.JANUARY, 24)),
        Map.entry(2040, LocalDate.of(2040, Month.FEBRUARY, 12)),
        Map.entry(2041, LocalDate.of(2041, Month.FEBRUARY, 1)),
        Map.entry(2042, LocalDate.of(2042, Month.JANUARY, 22)),
        Map.entry(2043, LocalDate.of(2043, Month.FEBRUARY, 10)),
        Map.entry(2044, LocalDate.of(2044, Month.JANUARY, 30)),
        Map.entry(2045, LocalDate.of(2045, Month.FEBRUARY, 17)),
        Map.entry(2046, LocalDate.of(2046, Month.FEBRUARY, 6)),
        Map.entry(2047, LocalDate.of(2047, Month.JANUARY, 26)),
        Map.entry(2048, LocalDate.of(2048, Month.FEBRUARY, 14)),
        Map.entry(2049, LocalDate.of(2049, Month.FEBRUARY, 2)),
        Map.entry(2050, LocalDate.of(2050, Month.JANUARY, 23))
    );

    /**
     * 节日定义类
     */
    private record Festival(String id, Predicate<LocalDate> matchesDate, String title, String subtitle,
                            ChatFormatting titleColor, List<Component> lines) {
        Festival(String id, int daysAfterLunarNewYear, String title, String subtitle,
                 String message, ChatFormatting titleColor, ChatFormatting messageColor) {
            this(id, today -> {
                LocalDate lunarNewYear = LUNAR_NEW_YEAR_DATES.get(today.getYear());
                return lunarNewYear != null && lunarNewYear.plusDays(daysAfterLunarNewYear).equals(today);
            }, title, subtitle, titleColor, List.of(
                    Component.literal(message).withStyle(messageColor),
                    Component.empty(),
                    Component.literal("—— ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal("万法皆通制作组")
                                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                            .append(Component.literal(" 敬上").withStyle(ChatFormatting.GRAY))
            ));
        }
    }

    private static final Map<String, Festival> FESTIVALS = new LinkedHashMap<>();

    static {
        // 元旦 - 1月1日
        Component members = Component.literal("梦云喵、星海、加达尔、二花喵、Heys、phoebe、积雨云、Sunny boy");
        Component team = Component.literal("万法皆通开发组")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD, ChatFormatting.UNDERLINE)
                .withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, members)));
        FESTIVALS.put("new_year", new Festival(
                "new_year",
                today -> today.getDayOfYear() == 1,
                "元旦·一元复始",
                "万象更新",
                ChatFormatting.GOLD,
                List.of(Component.literal("新的一年，愿你在方块世界里万法皆通，在方块世界外万事顺遂")
                        .withStyle(ChatFormatting.YELLOW)
                        .append(Component.literal("——by ").withStyle(ChatFormatting.GRAY))
                        .append(team)
                        .append(Component.literal("&最可爱的shion").withStyle(ChatFormatting.LIGHT_PURPLE)))
        ));

        // 大年初一（正月初一）
        FESTIVALS.put("lunar_new_year_day1", new Festival(
                "lunar_new_year_day1",
                0,
                "大年初一·开门红",
                "万法伊始",
                "新春甫至，紫气东来。愿您与女仆：法杖生辉光更耀，书卷常开墨愈浓。",
                ChatFormatting.GOLD,
                ChatFormatting.YELLOW
        ));

        // 大年初二（正月初二）
        FESTIVALS.put("lunar_new_year_day2", new Festival(
                "lunar_new_year_day2",
                1,
                "大年初二·回门",
                "主仆共鸣",
                "初二日暖，主仆同辉。祝您和女仆：主仆同心心意契，福泽双至共朝晖。",
                ChatFormatting.GOLD,
                ChatFormatting.YELLOW
        ));

        // 大年初三（正月初三）
        FESTIVALS.put("lunar_new_year_day3", new Festival(
                "lunar_new_year_day3",
                2,
                "大年初三·小年朝",
                "锐意进取",
                "初三赤狗，宜宅家，宜\"御火\"。愿您：御火迎难千嶂越，法力浩荡万般宁。",
                ChatFormatting.GOLD,
                ChatFormatting.YELLOW
        ));

        // 元宵节（正月十五 = 正月初一 + 14 天）
        FESTIVALS.put("lantern_festival", new Festival(
                "lantern_festival",
                14,
                "元宵节·圆满",
                "灯火映照法术书",
                "上元佳节，花灯如昼。愿您：灯火千盏照前路，万法归宗启新程。",
                ChatFormatting.LIGHT_PURPLE,
                ChatFormatting.AQUA
        ));
    }

    /**
     * 检查并发送节日祝福
     * 在玩家登录时调用
     */
    public static void checkAndSendGreeting(ServerPlayer player) {
        try {
            LocalDate today = LocalDate.now();
            int currentYear = today.getYear();

            // 检查所有节日
            for (Festival festival : FESTIVALS.values()) {
                if (festival.matchesDate.test(today)) {
                    FestivalGreetingData data = FestivalGreetingData.get(player.getServer());
                    // 检查今年是否已经发送过
                    if (!data.hasReceivedGreeting(player.getUUID(), festival.id, currentYear)) {
                        // 发送祝福
                        sendGreeting(player, festival);

                        // 标记为已发送
                        data.markGreetingReceived(player.getUUID(), festival.id, currentYear);

                        MaidSpellMod.LOGGER.info("Sent festival greeting '{}' to player {} for year {}",
                                festival.title, player.getName().getString(), currentYear);
                    }
                }
            }
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Failed to check/send festival greeting", e);
        }
    }

    /**
     * 发送节日祝福消息给玩家
     */
    private static void sendGreeting(ServerPlayer player, Festival festival) {
        // 发送空行
        player.sendSystemMessage(Component.literal(""));

        // 发送装饰线
        player.sendSystemMessage(Component.literal("═══════════════════════════════════")
                .withStyle(ChatFormatting.GRAY));

        // 发送标题
        player.sendSystemMessage(Component.literal("✨ " + festival.title + " ✨")
                .withStyle(festival.titleColor, ChatFormatting.BOLD));

        // 发送副标题
        player.sendSystemMessage(Component.literal("【" + festival.subtitle + "】")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));

        // 发送空行
        player.sendSystemMessage(Component.literal(""));

        // 发送祝福正文和署名
        festival.lines.forEach(player::sendSystemMessage);

        // 发送装饰线
        player.sendSystemMessage(Component.literal("═══════════════════════════════════")
                .withStyle(ChatFormatting.GRAY));

        // 发送空行
        player.sendSystemMessage(Component.literal(""));
    }

    /**
     * 手动触发节日祝福（用于测试）
     */
    public static void sendTestGreeting(ServerPlayer player, String festivalId) {
        Festival festival = FESTIVALS.get(festivalId);
        if (festival != null) {
            sendGreeting(player, festival);
            MaidSpellMod.LOGGER.info("Sent test greeting '{}' to player {}",
                    festival.title, player.getName().getString());
        } else {
            player.sendSystemMessage(Component.literal("未知的节日ID: " + festivalId)
                    .withStyle(ChatFormatting.RED));
        }
    }

    /**
     * 获取所有可用的节日ID（用于测试命令）
     */
    public static String[] getAllFestivalIds() {
        return FESTIVALS.keySet().toArray(new String[0]);
    }
}

