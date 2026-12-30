// Type of a text file imported with its content by Vite.
declare module '*.txt?raw' {
  const content: string;

  export default content;
}
