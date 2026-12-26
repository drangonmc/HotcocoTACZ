package cn.hotcoco.tacz;

/** Frame coordinates are relative to the center of the 0.75 block interaction area. */
public final class RackGrid {
    private RackGrid() {}
    public static int index(double x,double y,boolean reverse) {
        int column=Math.clamp((int)Math.floor(2 + x*4/.75),0,3);
        int row=Math.clamp((int)Math.floor(2 - y*4/.75),0,3);
        return (reverse ? 16+3-column : column) + row*4;
    }
}
