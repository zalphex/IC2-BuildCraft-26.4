package industry.check;

import industry.buildcraft.BuildCraft;
import industry.buildcraft.Duct;
import industry.buildcraft.Gel;
import industry.buildcraft.Station;
import industry.buildcraft.Gel.Stage;
import industry.ic2.FluidCatalog;
import industry.ic2.Stacks;
import industry.ic2.FluidCatalog.Spec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class StructureChecks {
    static void gel(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        BlockState state = BuildCraft.block("water_gel").defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        BlockState water = Blocks.WATER.defaultBlockState();

        for (Direction side : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH)) {
            level.setBlockAndUpdate(pos.relative(side), water);
        }

        level.setBlockAndUpdate(pos.west(), water.setValue(LiquidBlock.LEVEL, 3));
        state.tick(level, pos, level.getRandom());

        for (BlockPos target : List.of(pos, pos.north(), pos.east(), pos.south())) {
            h.assertTrue(level.getBlockState(target).getValue(Gel.STAGE) == Stage.SPREAD_1, "gel did not reach all 3 adjacent water sources");
        }

        h.assertTrue(level.getBlockState(pos.west()).is(Blocks.WATER), "consumed flowing water");
        state = state.setValue(Gel.STAGE, Stage.GELLING_0);
        level.setBlockAndUpdate(pos, state);
        state.tick(level, pos, level.getRandom());
        h.assertTrue(level.getBlockState(pos) == state, "dried next to water");
        level.setBlockAndUpdate(pos.west(), Blocks.AIR.defaultBlockState());

        for (int tick = 0; tick < 2; tick++) {
            level.getBlockState(pos).tick(level, pos, level.getRandom());
        }

        h.assertTrue(level.getBlockState(pos).getValue(Gel.STAGE) == Stage.GEL, "gel final");
        h.succeed();
    }

    static void frame(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        FactoryChecks.bc(h, 5, 2, 5, "frame");
        FactoryChecks.bc(h, 5, 3, 5, "frame");
        FactoryChecks.bc(h, 6, 2, 5, "quarry");
        BlockState state = level.getBlockState(pos);
        h.assertTrue(state.getValue(BlockStateProperties.UP) && state.getValue(BlockStateProperties.EAST), "frame connections");
        level.removeBlock(pos.above(), false);
        h.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.UP), "removed frame connection");
        h.assertTrue(Block.getDrops(state, level, pos, null, null, ItemStack.EMPTY).isEmpty(), "generated frame drop");
        h.succeed();
    }

    static void spring(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        FactoryChecks.bc(h, 5, 2, 5, "water_spring");
        h.runAfterDelay(6L, () -> {
            h.assertTrue(level.getBlockState(pos.above()).is(Blocks.WATER), "no water above spring");
            level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
            h.runAfterDelay(6L, () -> {
                h.assertTrue(level.getBlockState(pos.above()).is(Blocks.STONE), "spring displaced a block");
                h.succeed();
            });
        });
    }

    static void registry(GameTestHelper h) {
        int entries = 0;
        int ducts = 0;

        for (String[] row : BuildCraft.rows("registry")) {
            if (!row[0].equals("technical")) {
                h.assertTrue(!FactoryChecks.bs(row[1]).isEmpty(), row[1]);
            }

            if (!row[0].equals("item")) {
                BlockState state = BuildCraft.block(row[1]).defaultBlockState();
                if (state.hasBlockEntity()) {
                    Station station = (Station)BuildCraft.TYPE.get().create(h.absolutePos(BlockPos.ZERO), state);
                    h.assertTrue(station.id.equals(row[1]) && FactoryChecks.restore(h, station).id.equals(station.id), "state " + row[1]);
                    if (station instanceof Duct) {
                        ducts++;
                    }
                }
            }

            entries++;
        }

        h.assertTrue(entries == 210 && ducts == 46, "registry entries " + entries + " pipes " + ducts);
        int products = 0;

        for (Spec spec : FluidCatalog.all()) {
            if (spec.mod().equals("buildcraft")) {
                ItemStack bucket = FluidCatalog.bucket(spec.id());
                h.assertTrue(
                    Stacks.volume(bucket) == 1000 && Stacks.fluid(bucket).equals(spec.id()) && Stacks.fluid(Stacks.filled(spec.id(), 1000)).equals(spec.id()),
                    spec.id()
                );
                products++;
            }
        }

        h.assertTrue(products == 30, "expected all oil products");
        h.succeed();
    }
}
