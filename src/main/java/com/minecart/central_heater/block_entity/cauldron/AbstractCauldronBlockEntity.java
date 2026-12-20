package com.minecart.central_heater.block_entity.cauldron;

import com.minecart.central_heater.block.cauldron.CauldronBlock;
import com.minecart.central_heater.block.stove.BrickStoveBlock;
import com.minecart.central_heater.block.stove.GoldenStoveBlock;
import com.minecart.central_heater.block.stove.StoneStoveBlock;
import com.minecart.central_heater.capability.QueueItemStackHandler;
import com.minecart.central_heater.misc.enumeration.NetherFireState;
import com.minecart.central_heater.recipe.AllRecipe;
import com.minecart.central_heater.recipe.recipe_input.SmolderingRecipeInput;
import com.minecart.central_heater.recipe.recipe_types.SmolderingRecipe;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

public abstract class AbstractCauldronBlockEntity extends BlockEntity implements Nameable {
    @Nullable
    private Component name;

    public final int tier;

    private UUID placer;

    protected final QueueItemStackHandler container;
    private final LazyOptional<QueueItemStackHandler> itemHandlerCap;

    public int[][] progress;

    public final int fluidTankSize;
    protected final FluidTank fluidTank;
    private final LazyOptional<IFluidHandler> fluidCap;

    NonNullList<ItemStack> prevContainer;
    public boolean hasRecipe = false;

    protected AbstractCauldronBlockEntity(BlockEntityType<? extends AbstractCauldronBlockEntity> type, BlockPos pos, BlockState blockState, int tier) {
        super(type, pos, blockState);
        this.container = new QueueItemStackHandler(4, 1) {
            @Override
            protected void onContentsChanged() {
                updateBlockEntity();
            }
        };
        this.itemHandlerCap = LazyOptional.of(() -> this.container);

        this.prevContainer = NonNullList.withSize(4, ItemStack.EMPTY);
        this.progress = new int[3][4];

        this.fluidTankSize = 1000;
        this.fluidTank = new FluidTank(this.fluidTankSize) {
            @Override
            protected void onContentsChanged() {
                updateBlockEntity();
            }
        };
        this.fluidCap = LazyOptional.of(() -> this.fluidTank);

        this.tier = tier;
    }

    // --- Capabilities (Forge 1.20.1) ---
    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return itemHandlerCap.cast();
        }
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            return fluidCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        itemHandlerCap.invalidate();
        fluidCap.invalidate();
    }

    public Component getName() {
        return this.name != null ? this.name : Component.empty();
    }

    public Component getDisplayName() {
        return this.getName();
    }

    @Nullable
    public Component getCustomName() {
        return this.name;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("CustomName", 8)) {
            this.name = Component.Serializer.fromJson(tag.getString("CustomName"));
        }

        if (tag.contains("container")) {
            container.deserializeNBT(tag.getCompound("container"));
        }
        if (tag.contains("fluidTank")) {
            fluidTank.readFromNBT(tag.getCompound("fluidTank"));
        }

        int[] brewing = tag.getIntArray("brewingProgress");
        this.progress[0] = (brewing.length == 4) ? brewing : new int[4];

        int[] cooking = tag.getIntArray("cookingProgress");
        this.progress[1] = (cooking.length == 4) ? cooking : new int[4];

        int[] seething = tag.getIntArray("seethingProgress");
        this.progress[2] = (seething.length == 4) ? seething : new int[4];

        Collections.fill(prevContainer, ItemStack.EMPTY);
        if (tag.contains("prevContainer")) {
            ContainerHelper.loadAllItems(tag.getCompound("prevContainer"), prevContainer);
        }
        if (tag.hasUUID("placer")) {
            this.placer = tag.getUUID("placer");
        }
        this.hasRecipe = tag.getBoolean("hasRecipe");
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (this.name != null) {
            tag.putString("CustomName", Component.Serializer.toJson(this.name));
        }
        tag.put("container", container.serializeNBT());
        tag.put("fluidTank", fluidTank.writeToNBT(new CompoundTag()));
        tag.putIntArray("brewingProgress", progress[0]);
        tag.putIntArray("cookingProgress", progress[1]);
        tag.putIntArray("seethingProgress", progress[2]);
        CompoundTag prevContainerTag = new CompoundTag();
        ContainerHelper.saveAllItems(prevContainerTag, prevContainer);
        tag.put("prevContainer", prevContainerTag);
        if (this.placer != null) {
            tag.putUUID("placer", this.placer);
        }
        tag.putBoolean("hasRecipe", hasRecipe);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public QueueItemStackHandler getContainer() {
        return this.container;
    }

    public IFluidHandler getFluidTank() {
        return this.fluidTank;
    }

    public int getItemSlots() {
        return getItems().size();
    }

    public NonNullList<ItemStack> getItems() {
        return getContainer().get();
    }

    public ItemStack getStackInSlot(int i) {
        return getContainer().getStackInSlot(i);
    }

    public UUID getPlacer() {
        return placer;
    }

    public void setPlacer(UUID placer) {
        this.placer = placer;
    }

    public void updateBlockEntity() {
        setChanged();
        getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    public void updateBlockState(BlockState newState) {
        getLevel().setBlock(getBlockPos(), newState, Block.UPDATE_ALL);
        getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), newState, Block.UPDATE_ALL);
    }

    public void drop() {
        for (ItemStack stack : getItems())
            getLevel().addFreshEntity(new ItemEntity(getLevel(), getBlockPos().getX() + 0.5, getBlockPos().getY() + 0.5, getBlockPos().getZ() + 0.5, stack));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AbstractCauldronBlockEntity entity) {
        RecipeManager recipeManager = level.getRecipeManager();

        NonNullList<ItemStack> items = entity.getItems();
        int heat = entity.heatLevel().getState();
        int available = 0;
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stack = items.get(slot);
            boolean unchanged = !stack.isEmpty() && ItemStack.matches(entity.prevContainer.get(slot), stack);
            for (int[] progress : entity.progress) {
                progress[slot] = unchanged ? Math.max(progress[slot] - 2, 0) : 0;
            }
            if (unchanged) {
                entity.progress[heat][slot] += 3;
            }
            if (!stack.isEmpty()) {
                available |= 1 << slot;
            }
            entity.prevContainer.set(slot, stack.copy());
        }

        // Only original inputs can cook this tick. Outputs must earn their own progress,
        // even for a recipe that produces another valid input (or itself).
        entity.hasRecipe = false;
        boolean crafted = false;
        for (int mask = 0; mask < (1 << items.size()); mask++) {
            if ((mask & available) != mask) {
                continue;
            }
            NonNullList<ItemStack> ingredients = NonNullList.create();
            int minHeat = Integer.MAX_VALUE;
            for (int slot = 0; slot < items.size(); slot++) {
                if ((mask & (1 << slot)) != 0) {
                    ingredients.add(items.get(slot));
                    minHeat = Math.min(minHeat, entity.progress[heat][slot]);
                }
            }

            FluidStack tankFluid = entity.getFluidTank().getFluidInTank(0);
            SmolderingRecipeInput input = new SmolderingRecipeInput(ingredients, tankFluid, entity.tier, heat);
            Optional<SmolderingRecipe> recipeOptional = recipeManager.getRecipeFor(AllRecipe.SMOLDERING.get(), input, level);

            if (recipeOptional.isEmpty())
                continue;

            SmolderingRecipe recipe = recipeOptional.get();
            FluidStack fluidIngredient = recipe.getFluidIngredient(input, level.registryAccess());
            int time = recipe.getTime(input, level.registryAccess());
            NonNullList<ItemStack> results = recipe.assembleResults(input, level.registryAccess());
            FluidStack fluidResult = recipe.assembleFluidResult(input, level.registryAccess());

            // Each cauldron slot holds one item. Check the full output before consuming anything.
            long outputCount = results.stream().mapToLong(ItemStack::getCount).sum();
            if (outputCount > items.size() - entity.container.getQueueSize() + ingredients.size()) {
                continue;
            }
            int remainingFluid = tankFluid.getAmount() - fluidIngredient.getAmount();
            if (remainingFluid > 0 && !fluidResult.isEmpty() && !isSameFluid(tankFluid, fluidResult)) {
                continue;
            }
            if (fluidResult.getAmount() > entity.getFluidTank().getTankCapacity(0) - remainingFluid) {
                continue;
            }

            entity.hasRecipe = true;
            if (minHeat < time) {
                continue;
            }

            crafted = true;
            available &= ~mask;
            for (int slot = 0; slot < items.size(); slot++) {
                if ((mask & (1 << slot)) != 0) {
                    items.set(slot, ItemStack.EMPTY);
                    entity.prevContainer.set(slot, ItemStack.EMPTY);
                }
            }
            int slot = 0;
            for (ItemStack result : results) {
                ItemStack remaining = result.copy();
                while (!remaining.isEmpty()) {
                    while (!items.get(slot).isEmpty()) {
                        slot++;
                    }
                    items.set(slot++, remaining.split(1));
                }
            }
            entity.fluidTank.drain(fluidIngredient, IFluidHandler.FluidAction.EXECUTE);
            entity.getFluidTank().fill(fluidResult.copy(), IFluidHandler.FluidAction.EXECUTE);

            if (entity.placer != null && level instanceof ServerLevel serverLevel) {
                Player player = serverLevel.getPlayerByUUID(entity.placer);
                if (player instanceof ServerPlayer serverPlayer) {
                    CriteriaTriggers.RECIPE_CRAFTED.trigger(serverPlayer, recipe.getId(), results);
                }
            }
        }
        if (crafted) {
            entity.compactAfterCraft(available);
            entity.updateBlockEntity();
        }

        entity.updateBlockState(state.setValue(CauldronBlock.LEVEL, entity.calculateLight()));
    }

    // Keep each untouched ingredient's progress when closing gaps after a batch.
    private void compactAfterCraft(int available) {
        NonNullList<ItemStack> items = getItems();
        int dest = 0;
        for (int source = 0; source < items.size(); source++) {
            if (items.get(source).isEmpty()) {
                continue;
            }
            boolean untouched = (available & (1 << source)) != 0;
            items.set(dest, items.get(source));
            prevContainer.set(dest, untouched ? prevContainer.get(source) : ItemStack.EMPTY);
            for (int[] row : progress) {
                row[dest] = untouched ? row[source] : 0;
            }
            dest++;
        }
        for (; dest < items.size(); dest++) {
            items.set(dest, ItemStack.EMPTY);
            prevContainer.set(dest, ItemStack.EMPTY);
            for (int[] row : progress) {
                row[dest] = 0;
            }
        }
    }

    private static boolean isSameFluid(FluidStack a, FluidStack b) {
        return a.isFluidEqual(b) && FluidStack.areFluidStackTagsEqual(a, b);
    }

    private NetherFireState heatLevel() {
        BlockState state = getLevel().getBlockState(getBlockPos().below());
        if (state.getBlock() instanceof GoldenStoveBlock) {
            return state.getValue(GoldenStoveBlock.LIT_SOUL);
        } else if (state.getBlock() instanceof StoneStoveBlock || state.getBlock() instanceof BrickStoveBlock) {
            if (state.getValue(BlockStateProperties.LIT))
                return NetherFireState.BURN;
        }
        return NetherFireState.NONE;
    }

    public int calculateLight() {
        FluidState fluidState = getFluidTank().getFluidInTank(0).getFluid().defaultFluidState();
        int fluidLight = fluidState.createLegacyBlock().getLightEmission(level, getBlockPos());
        int itemLight = -1;
        for (ItemStack stack : getItems()) {
            if (stack.getItem() instanceof BlockItem blockItem) {
                itemLight = Math.max(itemLight, blockItem.getBlock().defaultBlockState().getLightEmission(level, getBlockPos()));
            }
        }
        return Math.max(fluidLight, itemLight);
    }

    // Both sides run the constructor, so initialized fields must survive server class stripping.
    public FluidStack clientFluidType = FluidStack.EMPTY;
    public float clientFluid = 0f;
    public float prevClientFluid = 0f;

    public float clientSpin = 0f;
    public float prevClientSpin = 0f;
    public float spinVelocity = 0f;
    public float prevSpinVelocity = 0f;

    @OnlyIn(Dist.CLIENT)
    public static void clientTick(Level level, BlockPos pos, BlockState state, AbstractCauldronBlockEntity entity) {
        FluidStack serverFluid = entity.getFluidTank().getFluidInTank(0);
        float serverAmount = serverFluid.getAmount();
        entity.prevClientFluid = entity.clientFluid;
        float clientAmount = entity.clientFluid;
        clientAmount = clientAmount * 0.8f + serverAmount * 0.2f;
        if (Math.abs(serverAmount - clientAmount) <= 1f)
            clientAmount = serverAmount;
        if (!serverFluid.isEmpty())
            entity.clientFluidType = serverFluid.copy();
        entity.clientFluid = clientAmount;

        entity.prevClientSpin = entity.clientSpin;
        entity.prevSpinVelocity = entity.spinVelocity;

        float maxSpeed = 2f;
        float acceleration = 0.5f;
        float brakeFactor = 0.15f;
        float stopThreshold = 3f;

        if (entity.hasRecipe) {
            if (entity.spinVelocity < maxSpeed) {
                entity.spinVelocity = Math.min(entity.spinVelocity + acceleration, maxSpeed);
            }
        } else {
            if (entity.spinVelocity == 0) {
                entity.clientSpin = 0;
                entity.prevClientSpin = 0;
                return;
            }
            if (entity.clientSpin > 300f) {
                float distanceRemaining = 360f - entity.clientSpin;
                float arrivalSpeed = distanceRemaining * brakeFactor;
                entity.spinVelocity = Math.min(entity.spinVelocity, arrivalSpeed);

                if (distanceRemaining < stopThreshold) {
                    entity.clientSpin = 0f;
                    entity.prevClientSpin = 0f;
                    entity.spinVelocity = 0f;
                    return;
                }
            } else {
                if (entity.spinVelocity < maxSpeed) {
                    entity.spinVelocity = Math.min(entity.spinVelocity + acceleration, maxSpeed);
                }
            }
        }

        entity.clientSpin += entity.spinVelocity;

        if (entity.clientSpin >= 360f) {
            entity.clientSpin -= 360f;
            entity.prevClientSpin -= 360f;
        }
    }
}