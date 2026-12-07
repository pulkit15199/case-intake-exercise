/// <reference types="vite/client" />

// Tell TypeScript that every *.module.css import returns a plain string-keyed object.
declare module '*.module.css' {
  const styles: Record<string, string>;
  export default styles;
}
