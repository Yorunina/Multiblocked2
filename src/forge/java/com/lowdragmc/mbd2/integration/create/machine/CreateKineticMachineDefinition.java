package com.lowdragmc.mbd2.integration.create.machine;

import com.lowdragmc.mbd2.MBD2;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import com.simibubi.create.api.stress.BlockStressValues;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegisterEvent;

public class CreateKineticMachineDefinition extends MBDMachineDefinition {
    final boolean bottomShaft;
    private final float impact;
    private final int generatedRPM;

    protected CreateKineticMachineDefinition(Builder builder) {
        super(builder);
        bottomShaft = builder.bottomShaft;
        impact = builder.impact;
        generatedRPM = builder.generatedRPM;
    }

    @Override
    public void onRegistry(RegisterEvent event) {
        if (!MBD2.isCreateLoaded()) throw new IllegalStateException(id() + " requires Create");
        super.onRegistry(event);
    }

    @Override
    public Block createBlock() {
        var block = new MBDKineticMachineBlock(properties(), this);
        if (generatedRPM > 0) {
            BlockStressValues.RPM.register(block, new BlockStressValues.GeneratedRpm(generatedRPM, false));
        } else {
            BlockStressValues.IMPACTS.register(block, () -> impact);
        }
        return block;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new MBDKineticMachineBlockEntity(this, pos, state);
    }

    @Override
    protected IO rotationIO() {
        return generatedRPM == 0 ? IO.IN : IO.OUT;
    }

    public int generatedRPM() {
        return generatedRPM;
    }

    public static class Builder extends MBDMachineDefinition.Builder {
        private boolean bottomShaft;
        private float impact;

        public Builder bottomShaft() {
            bottomShaft = true;
            return this;
        }
        private int generatedRPM;

        public Builder generator(int rpm) {
            if (rpm < 1 || rpm > 256) throw new IllegalArgumentException("Invalid generator RPM");
            generatedRPM = rpm;
            return this;
        }

        public Builder stressImpact(float impact) {
            if (!Float.isFinite(impact) || impact <= 0) throw new IllegalArgumentException("Invalid stress impact");
            this.impact = impact;
            return this;
        }

        @Override
        public MBDMachineDefinition build() {
            if (bottomShaft && generatedRPM != 0) throw new IllegalArgumentException("Bottom shaft is input only");
            if ((impact > 0) == (generatedRPM > 0)) {
                throw new IllegalArgumentException("Choose stressImpact or generator for " + id);
            }
            return new CreateKineticMachineDefinition(this);
        }
    }
}
