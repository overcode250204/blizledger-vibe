/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        ink: {
          950: '#10201B',
          900: '#152720',
          800: '#20352D',
          700: '#34483F',
          600: '#52645B',
        },
        paper: {
          50: '#F5F6F2',
          100: '#EAEEE8',
        },
        slate: {
          600: '#4F5E56',
          500: '#68766E',
        },
        ledger: {
          50: '#E9F2ED',
          100: '#D1E4D9',
          500: '#257154',
          600: '#1C6046',
          700: '#164D39',
        },
        amber: {
          50: '#FCF3E5',
          500: '#D98E2C',
          600: '#B87721',
        },
        crimson: {
          50: '#FBEAEA',
          500: '#C64545',
          600: '#A93838',
        },
        trace: {
          50: '#ECEEFF',
          500: '#4F5DFF',
          600: '#3E4BE0',
        },
      },
      fontFamily: {
        display: ['"IBM Plex Sans"', 'sans-serif'],
        body: ['"IBM Plex Sans"', 'sans-serif'],
        mono: ['"IBM Plex Mono"', 'monospace'],
      },
      boxShadow: {
        card: '0 1px 2px rgba(10, 14, 20, 0.04), 0 1px 1px rgba(10, 14, 20, 0.03)',
        pop: '0 8px 24px rgba(10, 14, 20, 0.12)',
      },
      borderRadius: {
        md: '6px',
        lg: '8px',
      },
      keyframes: {
        pulseDot: {
          '0%, 100%': { opacity: 1 },
          '50%': { opacity: 0.35 },
        },
        toastIn: {
          '0%': { transform: 'translateY(-8px)', opacity: 0 },
          '100%': { transform: 'translateY(0)', opacity: 1 },
        },
      },
      animation: {
        pulseDot: 'pulseDot 1.6s ease-in-out infinite',
        toastIn: 'toastIn 0.18s ease-out',
      },
    },
  },
  plugins: [],
}
