export function turnCamera(orbit, dx, dy) {
  orbit.tTheta -= dx * .0042;
  orbit.tPhi = Math.max(-.35, Math.min(1.32, orbit.tPhi + dy * .0032));
}

// CSS receives the same homogeneous coordinates as WebGL, with a top-left Y axis.
export function projectLyricPlane(center, right, down, width, height) {
  const x = width / (2 * center.w);
  const y = -height / (2 * center.w);
  return [
    right.x * x, right.y * y, 0, right.w / center.w,
    down.x * x, down.y * y, 0, down.w / center.w,
    0, 0, 1, 0,
    center.x * x, center.y * y, 0, 1,
  ];
}
