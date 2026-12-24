/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        bg:   "#0b0f14",
        panel:"#111822",
        line: "#1b2633",
        text: "#e6edf3",
        mute: "#8b9bab",
        ok:   "#4ade80",
        warn: "#facc15",
        bad:  "#f87171",
        accent:"#60a5fa"
      }
    }
  },
  plugins: []
};
