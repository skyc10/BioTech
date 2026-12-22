package biotech.content.gtnh;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.world.World;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.RecipeSorter;

import cpw.mods.fml.common.registry.GameRegistry;

/** BioTech's 3x3 patterns use plain materials only. Retain the vanilla recipe representation for NEI. */
public final class WorkbenchRecipe extends ShapedRecipes {

    static {
        // Keep the original reader sort key. Whichever station loads first registers the shared type exactly once.
        RecipeSorter.register(
            "biotech:records",
            WorkbenchRecipe.class,
            RecipeSorter.Category.SHAPED,
            "after:minecraft:shaped before:minecraft:shapeless");
    }

    public static void add(ItemStack output, String top, String middle, String bottom, Object... parts) {
        GameRegistry.addRecipe(new WorkbenchRecipe(output, top, middle, bottom, parts));
    }

    WorkbenchRecipe(ItemStack output, String top, String middle, String bottom, Object... parts) {
        super(3, 3, expand(top, middle, bottom, parts), output.copy());
    }

    private static ItemStack[] expand(String top, String middle, String bottom, Object[] parts) {
        if (top.length() != 3 || middle.length() != 3 || bottom.length() != 3 || parts.length % 2 != 0) {
            throw new IllegalArgumentException("Expected a 3x3 pattern and ingredient pairs");
        }
        String pattern = top + middle + bottom;
        Map<Character, ItemStack> bySymbol = new HashMap<>();
        for (int i = 0; i < parts.length; i += 2) {
            if (!(parts[i] instanceof Character)) throw new IllegalArgumentException("Missing ingredient symbol");
            char key = (Character) parts[i];
            if (key == ' ' || pattern.indexOf(key) < 0 || bySymbol.containsKey(key)) {
                throw new IllegalArgumentException("Invalid or duplicate ingredient symbol " + key);
            }
            bySymbol.put(key, ingredient(parts[i + 1]));
        }
        ItemStack[] cells = new ItemStack[9];
        for (int i = 0; i < cells.length; i++) {
            char key = pattern.charAt(i);
            if (key == ' ') continue;
            ItemStack expected = bySymbol.get(key);
            if (expected == null) throw new IllegalArgumentException("Unknown ingredient " + key);
            cells[i] = expected.copy();
        }
        if (bySymbol.isEmpty()) throw new IllegalArgumentException("Empty recipe");
        return cells;
    }

    private static ItemStack ingredient(Object part) {
        ItemStack stack;
        // Vanilla addShapedRecipe gives wildcards only to bare blocks. Explicit stacks keep their exact metadata.
        if (part instanceof Block) stack = new ItemStack((Block) part, 1, OreDictionary.WILDCARD_VALUE);
        else if (part instanceof Item) stack = new ItemStack((Item) part);
        else if (part instanceof ItemStack) stack = (ItemStack) part;
        else throw new IllegalArgumentException("Missing or unsupported workbench ingredient");
        if (stack.getItem() == null || stack.stackSize != 1
            || stack.hasTagCompound()
            || (!(part instanceof Block) && stack.getItemDamage() == OreDictionary.WILDCARD_VALUE)) {
            throw new IllegalArgumentException("Workbench cells require a single plain ingredient");
        }
        return stack;
    }

    @Override
    public boolean matches(InventoryCrafting grid, World world) {
        // Vanilla checks shape, mirror, item identity and metadata, but ignores names, stored state and count.
        if (grid.getSizeInventory() != 9 || !super.matches(grid, world)) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack input = grid.getStackInRowAndColumn(i % 3, i / 3);
            if (input == null) continue;
            if (input.hasTagCompound() || input.stackSize < 1
                || input.stackSize > Math.min(input.getMaxStackSize(), grid.getInventoryStackLimit())) return false;
        }
        return true;
    }
}
