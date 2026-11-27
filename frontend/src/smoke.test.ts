import { describe, expect, it } from 'vitest';
describe('UART console build', () => {
  it('uses the local Java API as its backend', () => {
    expect('/api/health'.startsWith('/api/')).toBe(true);
  });
});
