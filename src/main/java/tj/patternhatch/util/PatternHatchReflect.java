package tj.patternhatch.util;

import gregtech.api.capability.impl.MultiblockRecipeLogic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 跨 GT 分支的兼容工具。
 * <p>
 * 官方 GTCEu 里 {@code AbstractRecipeLogic#previousRecipe} 的类型是 {@code Recipe}；
 * 而 TJ 分支把它换成了带 LRU 缓存的 {@code RecipeLRUCache}。
 * 直接写 {@code workable.previousRecipe.clear()} 只有 TJ 分支能编译，
 * 这里用反射同时兼容两种形态。
 */
public final class PatternHatchReflect {

    private PatternHatchReflect() {
    }

    /**
     * 清掉机器上一次命中的配方（等价于「强制重搜」）。
     * <ul>
     *   <li>TJ 分支：previousRecipe 是缓存对象，调它的 {@code clear()}</li>
     *   <li>官方分支：previousRecipe 就是 Recipe 本身，置 null 即可</li>
     * </ul>
     */
    public static void clearPreviousRecipe(MultiblockRecipeLogic workable) {
        if (workable == null) {
            return;
        }
        Field field = findField(workable.getClass(), "previousRecipe");
        if (field == null) {
            return;
        }
        try {
            field.setAccessible(true);
            Object value = field.get(workable);
            if (value == null) {
                return;
            }
            try {
                Method clear = value.getClass().getMethod("clear");
                clear.invoke(value);
            } catch (NoSuchMethodException notACache) {
                field.set(workable, null);
            }
        } catch (Throwable ignored) {
            // 反射失败不影响主流程：调用方还会再执行 forceRecipeRecheck()
        }
    }

    private static Field findField(Class<?> type, String name) {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            try {
                return cursor.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        return null;
    }
}
