package biotech.content.plan;

import biotech.core.industry.bamboo.BambooLayout;

/** Growth rack counts exclude the existing furnace. The slicing tower includes its cutter. */
public final class BambooPlan {

    public static final BambooLayout WORKSHOP = new BambooLayout(5, 27, 32, 4, 48, 96);

    private BambooPlan() {}
}
