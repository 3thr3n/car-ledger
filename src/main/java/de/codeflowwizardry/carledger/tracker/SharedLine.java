package de.codeflowwizardry.carledger.tracker;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import de.codeflowwizardry.carledger.rest.car.track.TrackPoint;

/**
 * One line per street for the map, as the GPS drifts from drive to drive and
 * the
 * two directions use different lanes. {@link #add} all points in the order of
 * time, then {@link #apply} to each segment.
 * <p>
 * The pieces between the points are sampled every few meters on a grid of
 * {@link #CELL} meters, per axis of the direction. Each point then moves
 * sideways
 * onto the average of the samples around it with about its direction, of those
 * up to {@link #CELL} meters across its direction. A street
 * passed once stays as it is; the raw points aren't changed.
 */
final class SharedLine
{
	/** meters, the side of a cell; the average covers the eight around it too */
	static final double CELL = 8;
	/** meters between the samples of a piece */
	private static final double STEP = CELL / 2;
	/** a shorter piece has no direction, e.g. a car standing */
	private static final double MIN_PIECE = 1;
	/**
	 * axes of the direction over 180°, a sample counts for its axis and the two
	 * next to it
	 */
	static final int AXES = 8;
	/**
	 * meters across the direction: samples this near count fully, from
	 * {@link #CELL} on not
	 */
	private static final double SAME_STREET = 6;

	/** the sum of the samples of a cell and axis */
	private static final class Cell
	{
		double x;
		double y;
		int samples;
	}

	/** the passes through a cell and the eight around it, in any direction */
	private static final class Passes
	{
		int count;
		/** {@link #nanos} of the last sample, none yet */
		long last = Long.MIN_VALUE;
	}

	private final long gapNanos;
	private final LongMap<Cell> cells = new LongMap<>();
	private final LongMap<Passes> passes = new LongMap<>();
	/** of the flat projection, at the first point */
	private double lat0;
	private double lon0;
	private double cosLat;
	private TrackPoint previous;

	/**
	 * @param gap
	 *            a longer time without a point starts a new segment
	 */
	SharedLine(Duration gap)
	{
		this.gapNanos = gap.toNanos();
	}

	/** first run: sums the samples of the piece to the point */
	void add(TrackPoint point)
	{
		if (cosLat == 0)
		{
			lat0 = point.lat();
			lon0 = point.lon();
			cosLat = Math.cos(Math.toRadians(lat0));
		}
		if (previous != null && !longerThanGap(nanos(previous.ts()), nanos(point.ts())))
		{
			long ts = nanos(point.ts());
			double[] a = project(previous);
			double[] b = project(point);
			double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
			if (length >= MIN_PIECE)
			{
				int axis = axis(b[0] - a[0], b[1] - a[1]);
				int steps = (int) Math.ceil(length / STEP);
				for (int i = 1; i <= steps; i++)
				{
					double f = (double) i / steps;
					sample(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, axis, ts);
				}
			}
		}
		previous = point;
	}

	/** the next point isn't connected to the one before, e.g. another drive */
	void cut()
	{
		previous = null;
	}

	/**
	 * Second run, after all points were added
	 *
	 * @param segment
	 *            points without a gap between them
	 * @return the points moved onto the shared line, in their order
	 */
	List<TrackPoint> apply(List<TrackPoint> segment)
	{
		if (cells.isEmpty())
		{
			return segment;
		}
		int size = segment.size();
		double[][] projected = new double[size][];
		for (int i = 0; i < size; i++)
		{
			projected[i] = project(segment.get(i));
		}

		List<TrackPoint> moved = new ArrayList<>(size);
		for (int i = 0; i < size; i++)
		{
			moved.add(move(segment.get(i), projected, i));
		}
		return moved;
	}

	private TrackPoint move(TrackPoint point, double[][] projected, int i)
	{
		// the direction at the point: from the one before to the one after
		double[] before = projected[Math.max(0, i - 1)];
		double[] after = projected[Math.min(projected.length - 1, i + 1)];
		double dx = after[0] - before[0];
		double dy = after[1] - before[1];
		double length = Math.hypot(dx, dy);
		if (length < MIN_PIECE)
		{
			return point;
		}

		double px = projected[i][0];
		double py = projected[i][1];
		int axis = axis(dx, dy);
		long column = cell(px);
		long row = cell(py);
		Passes own = passes.get(key(column, row, 0));
		if (own == null || own.count < 2)
		{
			return point;
		}

		double ux = dx / length;
		double uy = dy / length;
		double x = 0;
		double y = 0;
		double samples = 0;
		for (int a = axis - 1; a <= axis + 1; a++)
		{
			int near = Math.floorMod(a, AXES);
			for (long c = column - 1; c <= column + 1; c++)
			{
				for (long r = row - 1; r <= row + 1; r++)
				{
					Cell cell = cells.get(key(c, r, near));
					if (cell != null)
					{
						// by the distance across, not the grid: a carriageway next to it in some cells
						// would pull the line back and forth (zigzag)
						double across = Math.abs((cell.x / cell.samples - px) * uy - (cell.y / cell.samples - py) * ux);
						double weight = Math.clamp((CELL - across) / (CELL - SAME_STREET), 0, 1);
						x += cell.x * weight;
						y += cell.y * weight;
						samples += cell.samples * weight;
					}
				}
			}
		}
		if (samples == 0)
		{
			return point;
		}

		// only the part across the direction
		double ox = x / samples - px;
		double oy = y / samples - py;
		double along = ox * ux + oy * uy;
		double mx = px + ox - along * ux;
		double my = py + oy - along * uy;
		return new TrackPoint(point.ts(), Math.toDegrees(my / TrackSimplifier.EARTH_RADIUS) + lat0,
				Math.toDegrees(mx / (TrackSimplifier.EARTH_RADIUS * cosLat)) + lon0, point.speed(), point.g());
	}

	private void sample(double x, double y, int axis, long ts)
	{
		long column = cell(x);
		long row = cell(y);
		Cell cell = cells.computeIfAbsent(key(column, row, axis), key -> new Cell());
		cell.x += x;
		cell.y += y;
		cell.samples++;
		// a drive next to it in the cell around counts as well
		for (long c = column - 1; c <= column + 1; c++)
		{
			for (long r = row - 1; r <= row + 1; r++)
			{
				Passes pass = passes.computeIfAbsent(key(c, r, 0), key -> new Passes());
				if (pass.last == Long.MIN_VALUE || longerThanGap(pass.last, ts))
				{
					pass.count++;
				}
				pass.last = ts;
			}
		}
	}

	/** like Duration.between(earlier, later) &gt; gap, without its objects */
	private boolean longerThanGap(long earlier, long later)
	{
		return later - earlier > gapNanos;
	}

	/**
	 * nanoseconds of the epoch, exact for the microseconds of the database (until
	 * 2262)
	 */
	static long nanos(OffsetDateTime ts)
	{
		return ts.toEpochSecond() * 1_000_000_000L + ts.getNano();
	}

	/** meters east and north of the first point, flat like the simplification */
	private double[] project(TrackPoint point)
	{
		return new double[] {
				Math.toRadians(point.lon() - lon0) * TrackSimplifier.EARTH_RADIUS * cosLat,
				Math.toRadians(point.lat() - lat0) * TrackSimplifier.EARTH_RADIUS
		};
	}

	/** the axis of the direction, both directions of a street share it */
	static int axis(double dx, double dy)
	{
		double angle = Math.atan2(dy, dx);
		if (angle < 0)
		{
			angle += Math.PI;
		}
		return Math.floorMod((int) Math.floor(angle / Math.PI * AXES), AXES);
	}

	private static long cell(double meters)
	{
		return (long) Math.floor(meters / CELL);
	}

	private static long key(long column, long row, int axis)
	{
		return (column & 0xFFFFFFFL) << 31 | (row & 0xFFFFFFFL) << 3 | axis;
	}
}
