const colors = [
  'background', 'foreground', 'card', 'card-foreground', 'popover', 'popover-foreground',
  'primary', 'primary-foreground', 'primary-hover', 'secondary', 'secondary-foreground',
  'secondary-hover', 'muted', 'muted-foreground', 'accent', 'accent-foreground', 'destructive',
  'destructive-foreground', 'destructive-surface', 'border', 'input', 'ring', 'success',
  'success-surface', 'warning', 'warning-surface', 'info', 'info-surface', 'sidebar', 'sidebar-foreground',
  'sidebar-primary', 'sidebar-primary-foreground', 'sidebar-accent', 'sidebar-accent-foreground',
  'sidebar-border', 'sidebar-ring',
  'chart-1', 'chart-2', 'chart-3', 'chart-4', 'chart-5',
];

function tokenColor(name) {
  return ({ opacityValue } = {}) => opacityValue === undefined
    ? `var(--${name})`
    : `color-mix(in srgb, var(--${name}) calc(${opacityValue} * 100%), transparent)`;
}

/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ['./src/**/*.{html,ts,scss}'],
  darkMode: 'class',
  theme: {
    extend: {
      colors: Object.fromEntries(colors.map((name) => [name, tokenColor(name)])),
      fontFamily: {
        sans: ['var(--font-sans)'],
        heading: ['var(--font-heading)'],
        serif: ['var(--font-serif)'],
        ui: ['var(--font-ui)'],
        mono: ['var(--font-mono)'],
      },
      borderRadius: { control: 'var(--radius-control)', surface: 'var(--radius-surface)' },
      transitionTimingFunction: { standard: 'var(--ease-standard)' },
    },
  },
};
