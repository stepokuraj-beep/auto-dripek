package com.example.autodrip;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class AutoDrip implements ClientModInitializer {
    static final String[] NAMES = {"Bardzo wolny", "Szybszy", "Jeszcze szybszy", "Mega szybki"};
    static final int[] DELAYS = {20, 10, 5, 1}; // w tickach (20 = 1 sekunda)

    static boolean enabled = false;
    static int speed = 0;

    private int stage = 0;
    private int wait = 0;
    private int oldSlot = 0;
    private BlockPos trapdoor;

    @Override
    public void onInitializeClient() {
        KeyMapping openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Otwórz AutoDrip", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "AutoDrip"));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openKey.consumeClick()) mc.setScreen(new Menu());
            tick(mc);
        });
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            stage = 0;
            return;
        }
        if (!enabled || mc.screen != null) {
            if (stage != 0) reset(mc);
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }

        if (stage == 0) {
            // Szukamy klapy, na którą patrzysz (od spodu albo z boku)
            if (!(mc.hitResult instanceof BlockHitResult hit)
                    || hit.getType() != HitResult.Type.BLOCK) {
                info(mc, "Popatrz na klapę");
                return;
            }

            BlockPos pos = hit.getBlockPos();
            BlockState state = mc.level.getBlockState(pos);
            if (!(state.getBlock() instanceof TrapDoorBlock) || state.is(Blocks.IRON_TRAPDOOR)) {
                info(mc, "Popatrz na drewnianą klapę");
                return;
            }
            if (state.getValue(TrapDoorBlock.OPEN)) {
                info(mc, "Zamknij klapę");
                return;
            }
            if (state.getValue(TrapDoorBlock.HALF) != Half.BOTTOM) {
                info(mc, "Klapa jest u góry bloku - postaw ją w dolnej połowie");
                return;
            }
            if (!mc.level.getBlockState(pos.below()).isAir()) {
                info(mc, "Pod klapą musi być puste miejsce");
                return;
            }

            for (int i = 0; i < 9; i++) {
                if (mc.player.getInventory().getItem(i).is(Items.POINTED_DRIPSTONE)) {
                    trapdoor = pos.immutable();
                    oldSlot = mc.player.getInventory().selected;
                    mc.player.getInventory().selected = i;
                    mc.options.keyShift.setDown(true); // kucamy, żeby nie otworzyć klapy za wcześnie
                    stage = 1;
                    wait = 2;
                    return;
                }
            }
            info(mc, "Brak dripstona na hotbarze");
        } else if (stage == 1) {
            // Stawiamy dripstona pod klapą
            if (isGoodTrapdoor(mc, trapdoor)) click(mc);
            mc.options.keyShift.setDown(false);
            stage = 2;
            wait = Math.max(2, DELAYS[speed]);
        } else {
            // Otwieramy klapę, tylko jeśli dripstone faktycznie się postawił
            if (isGoodTrapdoor(mc, trapdoor)
                    && mc.level.getBlockState(trapdoor.below()).is(Blocks.POINTED_DRIPSTONE)) {
                click(mc);
            }
            reset(mc);
            wait = DELAYS[speed];
        }
    }

    private void info(Minecraft mc, String text) {
        mc.player.displayClientMessage(Component.literal("AutoDrip: " + text), true);
    }

    private boolean isGoodTrapdoor(Minecraft mc, BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        return state.getBlock() instanceof TrapDoorBlock
                && !state.is(Blocks.IRON_TRAPDOOR)
                && !state.getValue(TrapDoorBlock.OPEN)
                && state.getValue(TrapDoorBlock.HALF) == Half.BOTTOM;
    }

    private void click(Minecraft mc) {
        BlockHitResult hit = new BlockHitResult(
                Vec3.atBottomCenterOf(trapdoor), Direction.DOWN, trapdoor, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private void reset(Minecraft mc) {
        mc.options.keyShift.setDown(false);
        mc.player.getInventory().selected = oldSlot;
        stage = 0;
        wait = 0;
    }

    static class Menu extends Screen {
        Menu() {
            super(Component.literal("AutoDrip"));
        }

        @Override
        protected void init() {
            int x = width / 2 - 80;
            int y = height / 2 - 70;

            addRenderableWidget(Button.builder(
                    Component.literal("AutoDrip: " + (enabled ? "§aWŁĄCZONY" : "§cWYŁĄCZONY")),
                    b -> {
                        enabled = !enabled;
                        rebuildWidgets();
                    }).bounds(x, y, 160, 20).build());

            for (int i = 0; i < NAMES.length; i++) {
                final int level = i;
                String label = (speed == i ? "§e> " : "") + NAMES[i];
                addRenderableWidget(Button.builder(Component.literal(label), b -> {
                    speed = level;
                    rebuildWidgets();
                }).bounds(x, y + 30 + i * 24, 160, 20).build());
            }
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            g.drawCenteredString(font, title, width / 2, height / 2 - 90, 0xFFFFFF);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
