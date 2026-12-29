/** Colours come from CSS variables in src/styles/app.css, which also holds the dark theme. */
const color = (name) => `rgb(var(--${name}) / <alpha-value>)`;

/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      fontFamily: {
        sans: ['"Segoe UI"', '"PingFang SC"', '"Microsoft YaHei"', '"Noto Sans CJK SC"', 'system-ui', 'sans-serif'],
      },
      colors: {
        page: color('page'),
        panel: color('panel'),
        sunken: color('sunken'),
        line: color('line'),
        ink: color('ink'),
        muted: color('muted'),
        accent: color('accent'),
        'accent-soft': color('accent-soft'),
        'on-accent': color('on-accent'),
        hot: color('hot'),
        'on-hot': color('on-hot'),
        warm: color('warm'),
        'on-warm': color('on-warm'),
        danger: color('danger'),
        ok: color('ok'),
      },
    },
  },
  plugins: [],
};
