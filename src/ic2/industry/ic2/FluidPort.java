package industry.ic2;

public interface FluidPort {
    int water();
    int lava();
    int capacity();
    boolean sendFluid();
    boolean acceptsFluid(boolean hot);
    void changeFluid(boolean hot, int amount);
}
