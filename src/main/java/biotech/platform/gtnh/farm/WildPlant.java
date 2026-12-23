package biotech.platform.gtnh.farm;

import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBush;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IIcon;
import net.minecraft.util.StatCollector;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.InteractionAccess;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Shared server-authoritative natural plant. Each instance has its own block, seed and product identity. */
public final class WildPlant extends BlockBush {

    public enum Habitat {
        BANK,
        WOOD,
        CAVE,
        COAST
    }

    private static final int RIPE = 3;
    public final String slug;
    public final String species;
    public final Habitat habitat;
    public final int productCount;
    public final int matureLight;
    public final boolean luminous;
    public final Item seed;
    public final Item product;
    @SideOnly(Side.CLIENT)
    private IIcon[] stages;

    public WildPlant(String slug, String species, Habitat habitat, int productCount, int matureLight,
        boolean luminous) {
        super(Material.plants);
        this.slug = slug;
        this.species = species;
        this.habitat = habitat;
        this.productCount = productCount;
        this.matureLight = matureLight;
        this.luminous = luminous;
        setBlockName("biotech." + slug);
        setStepSound(soundTypeGrass);
        setTickRandomly(true);
        setHardness(0.1F);
        setBlockBounds(0.08F, 0, 0.08F, 0.92F, luminous ? 0.62F : 0.94F, 0.92F);
        setCreativeTab(null);
        seed = new Seed().setUnlocalizedName("biotech." + slug + "_seed")
            .setTextureName("biotech:" + slug + "_seed")
            .setCreativeTab(CreativeTabs.tabMaterials);
        product = item(productId(), "biotech.plant." + slug + ".use");
    }

    private String productId() {
        return habitat == Habitat.BANK ? "silverthread_fibre" : slug + "_product";
    }

    private static Item item(String id, String tooltip) {
        return new Item() {

            @Override
            @SideOnly(Side.CLIENT)
            public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
                lines.add(StatCollector.translateToLocal(tooltip));
            }
        }.setUnlocalizedName("biotech." + id)
            .setTextureName("biotech:" + id)
            .setCreativeTab(CreativeTabs.tabMaterials);
    }

    public void register() {
        GameRegistry.registerBlock(this, (Class<? extends net.minecraft.item.ItemBlock>) null, slug);
        GameRegistry.registerItem(seed, slug + "_seed");
        GameRegistry.registerItem(product, productId());
        GameRegistry.registerWorldGenerator(new WildPatch(this), 30);
        WildPlants.add(this);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister icons) {
        stages = new IIcon[4];
        for (int i = 0; i <= RIPE; i++) stages[i] = icons.registerIcon("biotech:crops/" + slug + "/" + (i + 1));
        blockIcon = stages[RIPE];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return stages == null ? blockIcon : stages[meta & RIPE];
    }

    @Override
    public Item getItemDropped(int meta, Random random, int fortune) {
        return seed;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public Item getItem(World world, int x, int y, int z) {
        return seed;
    }

    @Override
    public boolean isReplaceable(net.minecraft.world.IBlockAccess world, int x, int y, int z) {
        return false;
    }

    @Override
    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        if (!luminous) return 0;
        int age = world.getBlockMetadata(x, y, z) & RIPE;
        return age == RIPE ? 10 : 2 + age;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderType() {
        return habitat == Habitat.WOOD ? biotech.platform.gtnh.client.VineRenderer.id : super.getRenderType();
    }

    // Upper two metadata bits store the clicked trunk face. Never turn a vine into a ground crop.
    static ForgeDirection face(int meta) {
        return ForgeDirection.getOrientation(2 + ((meta >> 2) & 3));
    }

    @Override
    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
        if (habitat != Habitat.WOOD) return;
        ForgeDirection d = face(world.getBlockMetadata(x, y, z));
        setBlockBounds(
            d.offsetX < 0 ? 0.68F : 0,
            0,
            d.offsetZ < 0 ? 0.68F : 0,
            d.offsetX > 0 ? 0.32F : 1,
            1,
            d.offsetZ > 0 ? 0.32F : 1);
    }

    boolean support(World w, int x, int y, int z, int meta) {
        if (habitat == Habitat.WOOD) {
            ForgeDirection d = face(meta);
            int i = x - d.offsetX, k = z - d.offsetZ;
            return w.blockExists(i, y, k) && w.getBlock(i, y, k)
                .isWood(w, i, y, k);
        }
        Block below = w.getBlock(x, y - 1, z);
        if (habitat == Habitat.CAVE) return below.getMaterial() == Material.rock && below != Blocks.bedrock
            && w.isSideSolid(x, y - 1, z, ForgeDirection.UP);
        if (habitat == Habitat.COAST) return below == Blocks.sand;
        return below == Blocks.grass || below == Blocks.dirt || below == Blocks.farmland;
    }

    boolean wet(World w, int x, int y, int z) {
        if (habitat == Habitat.WOOD) return true;
        if (habitat == Habitat.BANK && w.getBlock(x, y - 1, z) == Blocks.farmland
            && w.getBlockMetadata(x, y - 1, z) > 0) return true;
        int radius = habitat == Habitat.BANK ? 2 : 3;
        for (int i = x - radius; i <= x + radius; i++) for (int k = z - radius; k <= z + radius; k++) {
            if (!w.blockExists(i, y - 1, k)) continue;
            if (w.getBlock(i, y - 1, k)
                .getMaterial() == Material.water) return true;
            if (luminous && w.getBlock(i, y, k)
                .getMaterial() == Material.water) return true;
        }
        return false;
    }

    private boolean lit(World w, int x, int y, int z) {
        int light = w.getBlockLightValue(x, y, z);
        return luminous ? light <= 12 : light >= matureLight;
    }

    @Override
    public boolean canBlockStay(World w, int x, int y, int z) {
        int meta = w.getBlockMetadata(x, y, z);
        if (habitat == Habitat.WOOD) {
            ForgeDirection d = face(meta);
            if (!w.blockExists(x - d.offsetX, y, z - d.offsetZ)) return true;
        }
        return support(w, x, y, z, meta);
    }

    private boolean stage(World world, int x, int y, int z, int age) {
        int meta = (world.getBlockMetadata(x, y, z) & 12) | age;
        if (!world.setBlockMetadataWithNotify(x, y, z, meta, 2)) return false;
        if (luminous) world.func_147451_t(x, y, z);
        return true;
    }

    @Override
    public void updateTick(World world, int x, int y, int z, Random random) {
        if (world.isRemote) return;
        checkAndDropBlock(world, x, y, z);
        if (world.getBlock(x, y, z) != this) return;
        int age = world.getBlockMetadata(x, y, z) & RIPE;
        if (age < RIPE && lit(world, x, y, z) && wet(world, x, y, z)) stage(world, x, y, z, age + 1);
    }

    private boolean tell(EntityPlayer player, String key) {
        player.addChatMessage(
            new ChatComponentTranslation(
                "biotech.plant."
                    + (("denied".equals(key) || "ripe".equals(key) || "full".equals(key)) ? "" : slug + ".")
                    + key));
        return true;
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hx, float hy,
        float hz) {
        if (world.isRemote) return true;
        if (!InteractionAccess.online(world, player) || !InteractionAccess.editable(world, player, x, y, z)
            || player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64
            || player.openContainer != player.inventoryContainer
            || world.getBlock(x, y, z) != this) return tell(player, "denied");
        FieldNotes.note(player, species, FieldNotes.SEEN);
        if ((world.getBlockMetadata(x, y, z) & RIPE) != RIPE) {
            if (!wet(world, x, y, z)) return tell(player, "dry");
            if (!lit(world, x, y, z)) return tell(player, "dark");
            return tell(player, "young");
        }
        if (player.getHeldItem() != null || player.isSneaking()) return tell(player, "ripe");
        if (!support(world, x, y, z, world.getBlockMetadata(x, y, z))) return tell(player, "soil");
        ItemStack[] slots = player.inventory.mainInventory;
        int a = room(slots, seed, 1, -1), b = room(slots, product, productCount, a);
        if (a < 0 || b < 0) return tell(player, "full");
        if (!stage(world, x, y, z, luminous ? 0 : 1)) return true;
        put(slots, a, seed, 1);
        put(slots, b, product, productCount);
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
        world.playSoundEffect(x + 0.5, y + 0.5, z + 0.5, "dig.grass", 0.7F, 1.3F);
        FieldNotes.note(player, species, FieldNotes.PICKED | FieldNotes.SAMPLE);
        return tell(player, "picked");
    }

    static int room(ItemStack[] slots, Item item, int count, int reserved) {
        if (slots == null || item == null || count < 1 || count > new ItemStack(item).getMaxStackSize()) return -1;
        int free = -1;
        for (int i = 0; i < Math.min(36, slots.length); i++) {
            if (i == reserved) continue;
            ItemStack stack = slots[i];
            if (stack == null) {
                if (free < 0) free = i;
            } else if (stack.getItem() == item && stack.getItemDamage() == 0
                && !stack.hasTagCompound()
                && stack.stackSize > 0
                && stack.stackSize <= stack.getMaxStackSize() - count) return i;
        }
        return free;
    }

    private static void put(ItemStack[] slots, int slot, Item item, int count) {
        if (slots[slot] == null) slots[slot] = new ItemStack(item, count);
        else slots[slot].stackSize += count;
    }

    private final class Seed extends Item {

        private Seed() {
            super();
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
            lines.add(StatCollector.translateToLocal("biotech.plant." + slug + ".soil"));
            lines.add(StatCollector.translateToLocal("biotech.plant.atlas"));
            if (cpw.mods.fml.common.Loader.isModLoaded("cropsnh"))
                lines.add(StatCollector.translateToLocal("biotech.plant.sticks"));
        }

        @Override
        public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
            float hx, float hy, float hz) {
            if (world.isRemote) return true;
            boolean vine = habitat == Habitat.WOOD;
            if (vine ? side < 2 || side > 5 : side != 1) return tell(player, "soil");
            ForgeDirection d = ForgeDirection.getOrientation(side);
            int i = x + d.offsetX, j = y + d.offsetY, k = z + d.offsetZ;
            int meta = vine ? (side - 2) << 2 : 0;
            if (stack != player.getHeldItem() || stack.getItemDamage() != 0
                || stack.stackSize > stack.getMaxStackSize()
                || !player.isEntityAlive()
                || player.openContainer != player.inventoryContainer
                || j < 1
                || j > 255
                || !world.blockExists(i, j, k)
                || stack.stackSize < 1
                || !player.capabilities.allowEdit
                || world.restoringBlockSnapshots
                || player.worldObj != world
                || player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64
                || !StudyClaims.allowed(player.getUniqueID(), player.dimension, x >> 4, z >> 4)
                || !StudyClaims.allowed(player.getUniqueID(), player.dimension, i >> 4, k >> 4)
                || !world.canMineBlock(player, x, y, z)
                || !world.canMineBlock(player, i, j, k)
                || !player.canPlayerEdit(i, j, k, side, stack)) return tell(player, "denied");
            // Inside Forge placement snapshots, use the claim and edit checks above.
            if (!world.isAirBlock(i, j, k) || !support(world, i, j, k, meta)) return tell(player, "soil");
            if (!wet(world, i, j, k)) return tell(player, "dry");
            if (!world.setBlock(i, j, k, WildPlant.this, meta, 3)) return false;
            if (!player.capabilities.isCreativeMode) stack.stackSize--;
            world.playSoundEffect(i + 0.5, j, k + 0.5, "dig.grass", 0.5F, 1.0F);
            return true;
        }
    }
}
