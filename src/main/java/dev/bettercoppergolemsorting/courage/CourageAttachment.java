package dev.bettercoppergolemsorting.courage;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Registry entry for the per-entity courage data. */
public final class CourageAttachment {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, BetterCopperGolemSorting.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<CourageData>> COURAGE =
            ATTACHMENTS.register(
                    "courage",
                    () -> AttachmentType.builder(() -> CourageData.DEFAULT)
                            .serialize(CourageData.CODEC)
                            .build());

    private CourageAttachment() {}
}
