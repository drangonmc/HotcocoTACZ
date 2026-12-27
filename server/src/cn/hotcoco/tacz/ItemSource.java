package cn.hotcoco.tacz;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Keep the normal Bukkit build free of the 26.3 core classes. */
interface ItemSource {
    ItemStack create(String id, Material fallback);
    default String actual(ItemStack stack) { return ""; }
    default boolean nativeItems() { return false; }
    default String label() { return "兼容物品"; }
    default void enable(HotcocoTACZ plugin) {}
    default void close() {}

    static ItemSource open() {
        if (HotcocoTACZ.class.getResource("/cn/hotcoco/tacz/registration/items.tsv")==null)
            return (id,material) -> new ItemStack(material);
        try {
            return (ItemSource) Class.forName("cn.hotcoco.tacz.LophineSource",true,HotcocoTACZ.class.getClassLoader())
                    .getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError ex) {
            throw new IllegalStateException("原生物品未就绪。请使用匹配的 Lophine 26.3，并在 -jar 前加 -Dmorninggloryclip.enable.mixin=true",ex);
        }
    }
}
