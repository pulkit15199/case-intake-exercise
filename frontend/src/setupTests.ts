/// <reference types="@testing-library/jest-dom" />
import '@testing-library/jest-dom/vitest';

// jsdom does not implement scrollIntoView; stub it so scroll-related code
// in components doesn't throw during tests.
window.HTMLElement.prototype.scrollIntoView = function () { /* no-op in tests */ };
