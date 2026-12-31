package com.worldreset;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;

public class WorldResetScreen extends Screen {
    private String subtitle;
    private String error;
    private boolean backButtonAdded;

    public WorldResetScreen(String title, String subtitle) {
        super(new LiteralText(title));
        this.subtitle = subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    public void setError(String error) {
        this.error = error;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return error != null;
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);

        if (error != null && !backButtonAdded) {
            backButtonAdded = true;
            this.addButton(new ButtonWidget(
                    this.width / 2 - 100,
                    this.height / 2 + 24,
                    200,
                    20,
                    new LiteralText("Back to Title Screen"),
                    button -> {
                        if (this.client != null) {
                            this.client.openScreen(new TitleScreen());
                        }
                    }
            ));
        }

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        if (error != null) {
            this.drawCenteredString(matrices, this.textRenderer, "World Reset Error", centerX, centerY - 24, 0xFFFF5555);
            this.drawCenteredString(matrices, this.textRenderer, error, centerX, centerY - 4, 0xFFFFFFFF);
        } else {
            this.drawCenteredText(matrices, this.textRenderer, this.title, centerX, centerY - 14, 0xFFFFFFFF);
            if (subtitle != null) {
                this.drawCenteredString(matrices, this.textRenderer, subtitle, centerX, centerY + 4, 0xFFAAAAAA);
            }
        }

        super.render(matrices, mouseX, mouseY, delta);
    }
}
