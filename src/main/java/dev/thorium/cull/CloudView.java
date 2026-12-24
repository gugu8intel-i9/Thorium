package dev.thorium.cull;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;

/** Which cloud cells can be on screen: a cone around the view, wide enough that small turns need no new cloud mesh. */
public final class CloudView {
   private static final boolean OFF = Boolean.getBoolean("thorium.allClouds");
   private static final double TURN = Math.toRadians(10.0);
   /** Room for view bobbing and wobble effects, which bend the picture after the camera is placed. */
   private static final double SLACK = Math.toRadians(8.0);
   private static final float CELL = 12.0F;
   private static final float RISE = 16.0F;
   /** Half a cell's diagonal, a cell of drift and the rise allowed before a rebuild. */
   private static final double REACH = 9.0 + CELL * 1.5 + RISE;

   private final Vector3f forward = new Vector3f();
   private float bottomY = Float.NaN;
   private double halfAngle;
   private double cos;
   private double back;
   private boolean all = true;

   /** Follows the camera; true when the clouds must be gathered again. */
   public boolean update(float relativeBottomY) {
      if (OFF) {
         return false;
      }
      Minecraft minecraft = Minecraft.getInstance();
      Camera camera = minecraft.gameRenderer.mainCamera();
      double tan = Math.tan(Math.toRadians(camera.getFov()) * 0.5);
      double aspect = (double)minecraft.getWindow().getWidth() / Math.max(1, minecraft.getWindow().getHeight());
      double angle = Math.atan(tan * Math.sqrt(1.0 + aspect * aspect));
      boolean still = Math.abs(relativeBottomY - this.bottomY) <= RISE
         && camera.forwardVector().dot(this.forward) >= Math.cos(TURN)
         && angle <= this.halfAngle + Math.toRadians(1.0)
         && angle >= this.halfAngle - TURN;
      if (still) {
         return false;
      }
      this.forward.set(camera.forwardVector());
      this.bottomY = relativeBottomY;
      this.halfAngle = angle;
      double limit = angle + TURN + SLACK;
      this.all = limit > Math.toRadians(85.0);
      this.cos = Math.cos(limit);
      this.back = REACH / Math.sin(limit);
      return true;
   }

   public boolean mayShow(int cellX, int cellZ) {
      if (this.all) {
         return true;
      }
      // Moving the cone's tip back by this much keeps every cell that reaches into it.
      double x = cellX * CELL + this.forward.x * this.back;
      double y = this.bottomY + 2.0F + this.forward.y * this.back;
      double z = cellZ * CELL + this.forward.z * this.back;
      double ahead = x * this.forward.x + y * this.forward.y + z * this.forward.z;
      return ahead > 0.0 && ahead * ahead >= (x * x + y * y + z * z) * this.cos * this.cos;
   }
}
