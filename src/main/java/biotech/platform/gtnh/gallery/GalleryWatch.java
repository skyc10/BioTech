package biotech.platform.gtnh.gallery;

import java.lang.ref.WeakReference;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** Fixed equipment and recipe only. No live visit, player inventory or tank snapshot survives an attempt. */
final class GalleryWatch {

    enum State {
        READY,
        WAIT,
        INVALID
    }

    private final WeakReference<?>[] endpoints;
    private final Fluid acid;
    private final int volume;

    GalleryWatch(Object[] equipment, Fluid acid, int volume) {
        this.acid = acid;
        this.volume = volume;
        endpoints = new WeakReference<?>[equipment.length];
        for (int i = 0; i < equipment.length; ++i) endpoints[i] = new WeakReference<>(equipment[i]);
    }

    boolean matches(Object[] present, Fluid fluid, int charge) {
        if (acid == null || acid != fluid
            || volume <= 0
            || volume != charge
            || present.length == 0
            || present.length != endpoints.length) return false;
        for (int i = 0; i < present.length; ++i) {
            if (present[i] == null || present[i] != endpoints[i].get()) return false;
        }
        return true;
    }

    /** Only an actually empty tank counts as zero. Never make a malformed stack look empty. */
    int amount(FluidStack stack) {
        return stack == null ? 0 : amount(stack.getFluid(), stack.amount, stack.tag != null);
    }

    int amount(Fluid fluid, int amount, boolean tagged) {
        return fluid == acid && fluid != null && !tagged && amount > 0 ? amount : -1;
    }

    State stock(int returned, int sourceCapacity, int buffered, int bufferCapacity) {
        if (volume <= 0 || sourceCapacity < volume
            || bufferCapacity < volume
            || returned < 0
            || returned > volume
            || buffered < 0
            || buffered > volume) return State.INVALID;
        return returned == volume && buffered == 0 ? State.READY : State.WAIT;
    }
}
