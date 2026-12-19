import tsParser from '@typescript-eslint/parser';
import importX, { createNodeResolver } from 'eslint-plugin-import-x';

const features = ['auth', 'dispatch', 'work-orders'];

const zones = features.flatMap((feature) => {
  const featurePath = `./src/features/${feature}`;

  return [
    {
      target: ['./src/app', './src/shared', `./src/features/!(${feature})/**/*`],
      from: featurePath,
      except: ['./index.ts'],
      message: `Import from the public ${feature} index.ts.`,
    },
    {
      target: featurePath,
      from: `${featurePath}/index.ts`,
      message: `Within ${feature}, import directly from the module that defines the symbol.`,
    },
  ];
});

export default [
  {
    files: ['src/**/*.{js,jsx,ts,tsx}'],
    languageOptions: { parser: tsParser },
    plugins: { 'import-x': importX },
    settings: {
      'import-x/resolver-next': [
        createNodeResolver({
          extensions: ['.ts', '.tsx', '.js', '.jsx', '.json'],
          extensionAlias: { '.js': ['.ts', '.tsx', '.js'] },
        }),
      ],
    },
    rules: {
      'import-x/no-restricted-paths': ['error', { basePath: import.meta.dirname, zones }],
    },
  },
];
