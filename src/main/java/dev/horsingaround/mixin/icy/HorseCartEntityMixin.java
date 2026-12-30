package dev.horsingaround.mixin.icy;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.horsingaround.ride.CartTrail;
import dev.horsingaround.ride.IcyCompat;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Icy's carts, on both sides: behind a horse this mod rides the cart moves as CartTrail has it, instead of swinging round
 * the horse's middle and tilting as a whole. Icy's mod draws the cart and seats its riders by its heading, tilt and lift,
 * so setting those moves them all; only the lean across is new, drawn by RigModelMixin and RidePoser. A stagecoach has walls and a
 * floor to stand on where the entity is, so it is the entity that goes up and down and back; a cart's stays with its horse, and is drawn off it.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.entity.HorseCartEntity", remap = false)
public abstract class HorseCartEntityMixin implements CartTrail.Lean {
	@Shadow(remap = false)
	private float slackYaw;
	@Shadow(remap = false)
	private float slackYawO;
	@Shadow(remap = false)
	private float tilt;
	/** (Last tick's: Icy's mod has moved the tilt on already by the end of settle.) */
	@Shadow(remap = false)
	private float tiltO;
	/** How far Icy's mod lifts the cart onto the water its horse swims in. */
	@Shadow(remap = false)
	private float lift;

	@Shadow(remap = false)
	public abstract AbstractHorse boundHorse();

	@Shadow(remap = false)
	public abstract boolean isPlaced();

	@Shadow(remap = false)
	public abstract Vec3 gluedRenderPosition(float partialTick);

	@Shadow(remap = false)
	public abstract Vec3 renderSeat(Entity passenger, float partialTick);

	@Unique
	private final CartTrail.Axle horsingaround$axle = new CartTrail.Axle();
	@Unique
	private CartTrail.Shape horsingaround$shape = CartTrail.Shape.SMALL;
	/** (Apart from the axle: the box is made while the entity is being built, before the axle is.) */
	@Unique
	private float horsingaround$boxBehind;
	/** The heading its box was last made for, once it stands alone. */
	@Unique
	private float horsingaround$boxYaw;
	/** How far from the bench towards the horse the driver has moved, out of the rock behind it (0..1), and last tick. */
	@Unique
	private float horsingaround$pull;
	@Unique
	private float horsingaround$pullO;
	/** How far above the horse's own height the driver was put, by the horse's tick, and the tick before. */
	@Unique
	private float horsingaround$seatRise;
	@Unique
	private float horsingaround$seatRiseO;
	@Unique
	private int horsingaround$seatTick;

	@Inject(method = "settle", at = @At("TAIL"), remap = false)
	private void horsingaround$trail(final AbstractHorse horse, final Vec3 hitch, final CallbackInfo ci) {
		final RideState ride = RideStateHolder.managedRide(horse);
		if (ride == null) {
			horsingaround$standAlone();
			return;
		}
		final Entity cart = (Entity) (Object) this;
		final CartTrail.Shape shape = IcyCompat.cartShape(cart);
		final boolean coach = shape == CartTrail.Shape.COACH;
		this.horsingaround$shape = shape;
		// (A stagecoach's bench is clear of any horse as it is.)
		final double behind = coach ? 0.0 : CartTrail.behind(horse);
		this.horsingaround$axle.standBehind(behind);
		this.horsingaround$boxBehind = (float) behind;
		this.slackYaw = CartTrail.follow(this.horsingaround$axle, hitch.x, hitch.z, horse.yBodyRot, shape.rear() + behind, shape.frontRadius());
		this.horsingaround$axle.carryOver(ride, horse.tickCount);
		this.tilt = CartTrail.lean(
			this.horsingaround$axle, horse.level(), hitch.y + horsingaround$stepEase(horse, 1.0F), this.slackYaw, shape, this.tiltO,
			horse.getControllingPassenger() != null
		);
		// (Water holds the wheels up as ground does, CartTrail: Icy's own lift onto the water, which went by whether the horse
		// swam, would come on top. Going by the horse, the cart dropped to the bottom the moment the horse found its feet.)
		this.lift = coach ? (float) (this.horsingaround$axle.y(1.0F) - hitch.y) : 0.0F;
		this.horsingaround$pullO = this.horsingaround$pull;
		final Entity driver = horse.getControllingPassenger();
		// (Icy's mod stops a stagecoach at walls, so its bench is never in one.)
		if (driver != null && !coach) {
			final float wanted = CartTrail.seatPull(this.horsingaround$axle, shape, horse, driver, this.slackYaw);
			this.horsingaround$pull += Mth.clamp(wanted - this.horsingaround$pull, -RideTuning.CART_SEAT_BACK, RideTuning.CART_SEAT_PULL);
		} else {
			this.horsingaround$pull = 0.0F;
		}
	}

	/**
	 * Its horse dead, Icy's mod leaves this same cart standing where it is, and settle stops: its box goes back with it, and
	 * its wheels start afresh should it be hitched again. (The game's own method, here and for the box below: Icy's jar has
	 * those under the names its loader runs the game with, Fabric's before 26.1, Forge's for 1.20.1, or as written. Nothing
	 * here is renamed for the mixin.)
	 */
	@Inject(method = {"tick", "method_5773", "m_8119_"}, at = @At("HEAD"), remap = false)
	private void horsingaround$letGo(final CallbackInfo ci) {
		if (this.horsingaround$axle.placed() && isPlaced()) {
			horsingaround$standAlone();
		}
		final Entity cart = (Entity) (Object) this;
		// (On the client its heading is still being smoothed when it is let go, and the box goes by the heading.)
		if (cart.level().isClientSide() && isPlaced() && cart.getYRot() != this.horsingaround$boxYaw) {
			this.horsingaround$boxYaw = cart.getYRot();
			cart.setPos(cart.getX(), cart.getY(), cart.getZ());
		}
	}

	@Unique
	private void horsingaround$standAlone() {
		this.horsingaround$axle.lift();
		this.horsingaround$pull = 0.0F;
		this.horsingaround$pullO = 0.0F;
		if (this.horsingaround$boxBehind != 0.0F) {
			this.horsingaround$boxBehind = 0.0F;
			final Entity cart = (Entity) (Object) this;
			// (Makes the box again.)
			cart.setPos(cart.getX(), cart.getY(), cart.getZ());
		}
	}

	/** Where Icy's mod puts a stagecoach this tick: as far back as its shafts give and its tilt shortens it. */
	@ModifyVariable(method = "followHorse", at = @At("STORE"), ordinal = 2, remap = false)
	private Vec3 horsingaround$coachBehind(final Vec3 next) {
		if (!horsingaround$coach()) {
			return next;
		}
		final double behind = this.horsingaround$axle.behind();
		return next.add(Mth.sin(this.slackYaw * Mth.DEG_TO_RAD) * behind, 0.0, -Mth.cos(this.slackYaw * Mth.DEG_TO_RAD) * behind);
	}

	/** Icy's mod holds a stagecoach at a wall by putting its horse back each tick: the horse has stopped, it doesn't trot on the spot. */
	@Inject(method = "stopTow", at = @At("HEAD"), remap = false)
	private void horsingaround$held(final AbstractHorse lead, final CallbackInfo ci) {
		final RideState ride = RideStateHolder.managedRide(lead);
		// (Backing off, it has to gather way to pull clear.)
		if (ride != null && ride.speed > 0.0F) {
			ride.speed = 0.0F;
		}
	}

	@Unique
	private boolean horsingaround$coach() {
		return this.horsingaround$shape == CartTrail.Shape.COACH && horsingaround$rolling();
	}

	/** The cart stands further behind the horse: drawn there... */
	@ModifyReturnValue(method = "gluedRenderPosition", at = @At("RETURN"), remap = false)
	private Vec3 horsingaround$drawnBehind(final Vec3 at, final float partialTick) {
		if (at == null || !horsingaround$rolling() || horsingaround$coach()) {
			return at;
		}
		final double behind = this.horsingaround$axle.behind(partialTick);
		final float yaw = horsingaround$yaw(partialTick) * Mth.DEG_TO_RAD;
		return at.add(Mth.sin(yaw) * behind, 0.0, -Mth.cos(yaw) * behind);
	}

	/** ...with its bench, where Icy's mod seats and draws the driver from, and from where it holds the reins... */
	@ModifyReturnValue(method = "name=/^benchSeatOffset$/ desc=/IFFF/", at = @At("RETURN"), remap = false)
	private static Vec3 horsingaround$benchBehind(final Vec3 seat, final AbstractHorse horse, final int index, final float yaw, final float tilt, final float lift) {
		final CartTrail.Lean cart = IcyCompat.cartLean(horse);
		return cart == null ? seat : cart.horsingaround$seat(seat, yaw);
	}

	/**
	 * Icy's mod has the driver behind the horse at the horse's height: in a cave that was inside the rock, though drawn up on
	 * the cart (user, 2026-12-27). So the driver is where the cart is drawn, and where that is rock too, up on the horse.
	 */
	@Override
	public Vec3 horsingaround$seat(final Vec3 seat, final float yaw) {
		final AbstractHorse horse = horsingaround$rolling() ? boundHorse() : null;
		if (horse == null) {
			return seat;
		}
		final float rad = yaw * Mth.DEG_TO_RAD;
		if (horsingaround$coach()) {
			return horsingaround$coachSeat(horse, seat, rad);
		}
		if (!Float.isNaN(CartTrail.drawing) && horse.level().isClientSide()) {
			// (Being drawn, as far behind as the cart is drawn: a tick's distance apart, the rider shook against it. Its rise is in already, renderLift.)
			final double behind = this.horsingaround$axle.behind(CartTrail.drawing);
			final double keep = 1.0 - Mth.lerp(CartTrail.drawing, this.horsingaround$pullO, this.horsingaround$pull);
			return new Vec3((seat.x + Mth.sin(rad) * behind) * keep, seat.y - horsingaround$rise(CartTrail.drawing) * (1.0 - keep), (seat.z - Mth.cos(rad) * behind) * keep);
		}
		final double behind = this.horsingaround$axle.behind();
		final double keep = 1.0 - this.horsingaround$pull;
		if (horse.tickCount != this.horsingaround$seatTick) {
			this.horsingaround$seatTick = horse.tickCount;
			this.horsingaround$seatRiseO = this.horsingaround$seatRise;
		}
		this.horsingaround$seatRise = (float) (horsingaround$rise(1.0F) * keep);
		return new Vec3((seat.x + Mth.sin(rad) * behind) * keep, seat.y + this.horsingaround$seatRise, (seat.z - Mth.cos(rad) * behind) * keep);
	}

	/**
	 * A stagecoach's bench, already as high as the coach. It stands beside the horse, square to the horse, while Icy's mod has the
	 * bench beside it square to the coach: the same with Icy's few degrees between them, half a block off in a tight turn.
	 */
	@Unique
	private Vec3 horsingaround$coachSeat(final AbstractHorse horse, final Vec3 seat, final float rad) {
		final boolean drawn = !Float.isNaN(CartTrail.drawing) && horse.level().isClientSide();
		if (!drawn && horse.tickCount != this.horsingaround$seatTick) {
			this.horsingaround$seatTick = horse.tickCount;
			this.horsingaround$seatRiseO = this.horsingaround$seatRise;
			this.horsingaround$seatRise = this.lift;
		}
		final double behind = drawn ? this.horsingaround$axle.behind(CartTrail.drawing) : this.horsingaround$axle.behind();
		final float horseRad = (drawn ? Mth.rotLerp(CartTrail.drawing, horse.yBodyRotO, horse.yBodyRot) : horse.yBodyRot) * Mth.DEG_TO_RAD;
		final double beside = this.horsingaround$shape.lateral();
		return seat.add(
			Mth.sin(rad) * behind + (Mth.cos(horseRad) - Mth.cos(rad)) * beside, 0.0, -Mth.cos(rad) * behind + (Mth.sin(horseRad) - Mth.sin(rad)) * beside
		);
	}

	@Override
	public Vec3 horsingaround$drawnSeat(final Entity passenger, final float partialTick) {
		return renderSeat(passenger, partialTick);
	}

	@Override
	public float horsingaround$seatRise(final float partialTick) {
		return horsingaround$rise(partialTick) * (1.0F - Mth.lerp(partialTick, this.horsingaround$pullO, this.horsingaround$pull))
			- Mth.lerp(partialTick, this.horsingaround$seatRiseO, this.horsingaround$seatRise);
	}

	/** ...and where it can be clicked and bumped into. */
	//? if >=1.21.2 {
	@ModifyVariable(method = {"makeBoundingBox", "method_65341"}, at = @At("HEAD"), argsOnly = true, remap = false)
	private Vec3 horsingaround$boxBehind(final Vec3 pos) {
		final float rad = ((Entity) (Object) this).getYRot() * Mth.DEG_TO_RAD;
		return this.horsingaround$boxBehind == 0.0F ? pos : pos.add(Mth.sin(rad) * this.horsingaround$boxBehind, 0.0, -Mth.cos(rad) * this.horsingaround$boxBehind);
	}
	//?} else {
	/*// (Before 1.21.2 the box is made where the entity is, not for a position handed in.)
	@ModifyReturnValue(method = {"makeBoundingBox", "method_33332", "m_142242_"}, at = @At("RETURN"), remap = false)
	private net.minecraft.world.phys.AABB horsingaround$boxBehind(final net.minecraft.world.phys.AABB box) {
		final float rad = ((Entity) (Object) this).getYRot() * Mth.DEG_TO_RAD;
		return this.horsingaround$boxBehind == 0.0F ? box : box.move(Mth.sin(rad) * this.horsingaround$boxBehind, 0.0, -Mth.cos(rad) * this.horsingaround$boxBehind);
	}
	*///?}

	/** Icy's mod draws the cart and the seats on it this high above the horse: this mod's rise goes on top of its float. */
	@ModifyReturnValue(method = "renderLift", at = @At("RETURN"), remap = false)
	private float horsingaround$drawnLift(final float lift, final float partialTick) {
		return horsingaround$coach() ? lift : lift + horsingaround$rise(partialTick);
	}

	@Inject(method = "renderSeat", at = @At("HEAD"), remap = false)
	private void horsingaround$seatDrawn(final Entity passenger, final float partialTick, final CallbackInfoReturnable<Vec3> cir) {
		CartTrail.drawing = partialTick;
	}

	/** A seat leans over with the cart, about the cart's long axis, on the ground under its middle. */
	@Inject(method = "renderSeat", at = @At("RETURN"), cancellable = true, remap = false)
	private void horsingaround$leanSeat(final Entity passenger, final float partialTick, final CallbackInfoReturnable<Vec3> cir) {
		CartTrail.drawing = Float.NaN;
		final float roll = horsingaround$roll(partialTick) * Mth.DEG_TO_RAD;
		final Vec3 base = roll == 0.0F ? null : gluedRenderPosition(partialTick);
		if (base == null) {
			return;
		}
		final Vec3 seat = cir.getReturnValue();
		//? if >=1.20.5 {
		final Vec3 riding = passenger.getVehicle() == null ? Vec3.ZERO : passenger.getVehicleAttachmentPoint(passenger.getVehicle());
		//?} else
		/*final Vec3 riding = Vec3.ZERO;*/
		final float yaw = horsingaround$yaw(partialTick) * Mth.DEG_TO_RAD;
		final double leftX = Mth.cos(yaw);
		final double leftZ = Mth.sin(yaw);
		final double left = (seat.x + riding.x - base.x) * leftX + (seat.z + riding.z - base.z) * leftZ;
		final double up = seat.y + riding.y - base.y;
		final double moveLeft = left * (Mth.cos(roll) - 1.0F) - up * Mth.sin(roll);
		final double moveUp = left * Mth.sin(roll) + up * (Mth.cos(roll) - 1.0F);
		cir.setReturnValue(seat.add(leftX * moveLeft, moveUp, leftZ * moveLeft));
	}

	@Override
	public boolean horsingaround$rolling() {
		return this.horsingaround$axle.placed() && !isPlaced();
	}

	@Override
	public float horsingaround$roll(final float partialTick) {
		return this.horsingaround$axle.roll(partialTick);
	}

	@Override
	public float horsingaround$yaw(final float partialTick) {
		return Mth.rotLerp(partialTick, this.slackYawO, this.slackYaw);
	}

	@Override
	public double horsingaround$turned(final float partialTick) {
		return this.horsingaround$axle.turned(partialTick);
	}

	@Override
	public float horsingaround$rise(final float partialTick) {
		final AbstractHorse horse = horsingaround$rolling() ? boundHorse() : null;
		if (horse == null) {
			return 0.0F;
		}
		// (On its own wheels; afloat, as the horse is drawn.)
		final double y = this.horsingaround$axle.y(partialTick);
		return Double.isNaN(y)
			? horsingaround$stepEase(horse, partialTick) - (float) this.horsingaround$axle.behind(partialTick) * Mth.sin(Mth.lerp(partialTick, this.tiltO, this.tilt) * Mth.DEG_TO_RAD)
			: (float) (y - Mth.lerp(partialTick, horse.yo, horse.getY()));
	}

	@Override
	public float horsingaround$drawnAbove(final float partialTick) {
		return horsingaround$coach() ? 0.0F : horsingaround$rise(partialTick);
	}

	@Override
	public float horsingaround$belowHitch(final float partialTick) {
		final AbstractHorse horse = horsingaround$rolling() ? boundHorse() : null;
		return horse == null ? 0.0F : horsingaround$stepEase(horse, partialTick) - horsingaround$rise(partialTick);
	}

	@Override
	public float horsingaround$travel(final int wheel, final float partialTick) {
		return this.horsingaround$axle.travel(wheel, partialTick);
	}

	@Override
	public float horsingaround$offRamp(final int wheel) {
		return this.horsingaround$axle.offRamp(wheel);
	}

	@Override
	public float horsingaround$tilt(final float partialTick) {
		return Mth.lerp(partialTick, this.tiltO, this.tilt);
	}

	@Override
	public double horsingaround$behind(final float partialTick) {
		return this.horsingaround$axle.behind(partialTick);
	}

	@Override
	public double horsingaround$standing() {
		return this.horsingaround$axle.standing();
	}

	@Override
	public float horsingaround$horseYaw(final float partialTick) {
		final AbstractHorse horse = boundHorse();
		return horse == null ? horsingaround$yaw(partialTick) : Mth.rotLerp(partialTick, horse.yBodyRotO, horse.yBodyRot);
	}

	@Override
	public double horsingaround$behind() {
		return this.horsingaround$axle.behind();
	}

	@Override
	public double horsingaround$aside(final double x, final double z, final float partialTick) {
		// (That line goes through a stagecoach itself, and through the horse of any other.)
		final Entity on = horsingaround$coach() ? (Entity) (Object) this : boundHorse();
		if (on == null) {
			return 0.0;
		}
		final float yaw = horsingaround$yaw(partialTick) * Mth.DEG_TO_RAD;
		return (x - Mth.lerp(partialTick, on.xo, on.getX())) * Mth.cos(yaw) + (z - Mth.lerp(partialTick, on.zo, on.getZ())) * Mth.sin(yaw);
	}

	@Override
	public boolean horsingaround$blockedBehind() {
		final AbstractHorse horse = boundHorse();
		return horse != null && CartTrail.blockedBehind(this.horsingaround$axle, horse.level(), horse.getY(), this.slackYaw);
	}

	@Unique
	private static float horsingaround$stepEase(final AbstractHorse horse, final float partialTick) {
		final RideState ride = RideStateHolder.managedRide(horse);
		return ride == null ? 0.0F : ride.heightOffset(partialTick);
	}
}
