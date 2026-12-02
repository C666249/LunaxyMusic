import { defaultGlass, glassFields, normalizeGlass } from './glass-material.mjs';

const key = 'lunaxy.glass.v1';
export let glassPreferences = defaultGlass;
try { glassPreferences = normalizeGlass(JSON.parse(localStorage.getItem(key) || 'null')); } catch {}

export function bindGlassPreferences(container, reset) {
  function paintFallback() {
    const style = document.documentElement.style;
    style.setProperty('--glass-tint-shift', (glassPreferences.tint - defaultGlass.tint).toFixed(2));
    style.setProperty('--glass-light-shift', (glassPreferences.highlight - defaultGlass.highlight).toFixed(2));
  }
  function save() {
    try { localStorage.setItem(key, JSON.stringify(glassPreferences)); } catch {}
  }
  const sliders = Object.entries(glassFields).map(([name, field]) => {
    const row = document.createElement('label');
    row.className = 'glass-option';
    const title = document.createElement('span');
    title.textContent = field.label;
    const slider = document.createElement('input');
    slider.type = 'range';
    slider.min = field.min;
    slider.max = field.max;
    slider.step = field.step;
    slider.dataset.glassSetting = name;
    slider.setAttribute('aria-label', field.label);
    const output = document.createElement('output');
    const paint = () => {
      const value = glassPreferences[name];
      slider.value = value;
      const shown = field.unit === '%' ? value * 100 : value;
      output.textContent = shown.toFixed(field.digits) + field.unit;
      slider.setAttribute('aria-valuetext', output.textContent);
    };
    slider.addEventListener('input', () => {
      glassPreferences = { ...glassPreferences, [name]: slider.valueAsNumber };
      paint();
      paintFallback();
    });
    slider.addEventListener('change', save);
    row.append(title, output, slider);
    container.appendChild(row);
    paint();
    return paint;
  });
  reset.addEventListener('click', () => {
    glassPreferences = defaultGlass;
    sliders.forEach(paint => paint());
    paintFallback();
    save();
  });
  paintFallback();
}
