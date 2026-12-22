package io.github.eeeeeeruki.moreae2block.create;

import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;

import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Create が入っているクライアントだけで読み込まれる。 */
public final class CreateClientCompat {
    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterMenuScreensEvent.class, event -> event.register(
                CreateCompat.ROTATION_CONVERTER_MENU.get(), RotationConverterScreen::new));
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> event.registerBlockEntityRenderer(
                CreateCompat.ROTATION_CONVERTER_BE.get(), RotationConverterRenderer::new));
        modBus.addListener(FMLClientSetupEvent.class, event -> registerVisual());
    }

    /** Flywheel が有効な時の軸の表示（無効な時は RotationConverterRenderer が描く） */
    private static void registerVisual() {
        SimpleBlockEntityVisualizer.builder(CreateCompat.ROTATION_CONVERTER_BE.get())
                .factory(OrientedRotatingVisual.of(AllPartialModels.SHAFT_HALF))
                .skipVanillaRender(be -> true)
                .apply();
    }

    private CreateClientCompat() {
    }
}
