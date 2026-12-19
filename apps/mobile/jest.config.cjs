module.exports = {
  preset: 'jest-expo',
  roots: ['<rootDir>/test'],
  setupFilesAfterEnv: ['<rootDir>/test/setup.ts'],
  clearMocks: true,
  passWithNoTests: false,
};
