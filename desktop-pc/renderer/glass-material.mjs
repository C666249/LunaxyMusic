export const glassFields = Object.freeze({
  dispersionGain: { label: '色散增益', min: 0, max: 4, step: .1, digits: 1, value: 1, unit: '×' },
  refractionIndex: { label: '折射系数', min: 1, max: 2.2, step: .01, digits: 2, value: 1.4, unit: '' },
  thickness: { label: '折射厚度', min: 0, max: 32, step: 1, digits: 0, value: 10, unit: ' px' },
  rimWidth: { label: '折射边缘宽度', min: 3, max: 25, step: 1, digits: 0, value: 6, unit: ' px' },
  highlight: { label: '边缘高光', min: 0, max: .9, step: .01, digits: 0, value: .14, unit: '%' },
  tint: { label: '玻璃染色', min: 0, max: .7, step: .01, digits: 0, value: .28, unit: '%' },
});
export const defaultGlass = Object.freeze(Object.fromEntries(
  Object.entries(glassFields).map(([key, field]) => [key, field.value]),
));

export function normalizeGlass(input) {
  return Object.fromEntries(Object.entries(glassFields).map(([key, field]) => {
    const value = input?.[key];
    return [key, Number.isFinite(value) ? Math.max(field.min, Math.min(field.max, value)) : field.value];
  }));
}

export const glassVertexShader = `
  varying vec2 glassUV;
  void main() {
    glassUV = uv;
    gl_Position = vec4(position.xy, 0.0, 1.0);
  }
`;

export const glassFragmentShader = `
  uniform sampler2D backdrop;
  uniform vec2 size;
  uniform float dispersionGain;
  uniform float refractionIndex;
  uniform float thickness;
  uniform float rimWidth;
  uniform float highlight;
  uniform float tint;
  varying vec2 glassUV;

  vec3 sampleScene(vec2 uv) {
    vec4 scene = texture2D(backdrop, clamp(uv, vec2(0.0), vec2(1.0)));
    return scene.rgb + (1.0 - scene.a) * vec3(0.035, 0.039, 0.070);
  }

  void main() {
    vec2 halfSize = size * 0.5;
    float radius = min(28.0, halfSize.y);
    vec2 point = (glassUV - 0.5) * size;
    vec2 axes = abs(point) - (halfSize - radius);
    float distance = length(max(axes, 0.0)) + min(max(axes.x, axes.y), 0.0) - radius;
    if (distance > 0.0) discard;

    vec2 normal = sign(point) * max(axes, 0.0);
    normal /= max(0.001, length(normal));
    float rim = 1.0 - smoothstep(0.0, rimWidth, -distance);
    // Normalize to the approved 1.40 preset. This is a screen-space optical approximation.
    float refraction = (1.0 - 1.0 / refractionIndex) / (1.0 - 1.0 / 1.4);
    vec2 lens = glassUV - normal * rim * rim * thickness * refraction / size;
    vec2 fringe = normal * rim * 1.2 * dispersionGain * refraction / size;
    vec3 scene = sampleScene(lens);
    scene.r = sampleScene(lens + fringe).r;
    scene.b = sampleScene(lens - fringe).b;

    float light = 0.20 + 0.80 * max(0.0, dot(normal, vec2(-0.4, 0.92)));
    float reflection = rim * rim * light * highlight;
    vec3 tinted = mix(scene, vec3(0.10, 0.12, 0.20), tint);
    gl_FragColor = vec4(tinted + reflection * vec3(0.75, 0.81, 1.0), 1.0);
  }
`;
