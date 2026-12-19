import { MongoServerError, ReadConcern, type Db } from 'mongodb';
import { createApplicationIndexes } from './migrations/001-application-indexes.ts';

interface AppliedMigration {
  _id: number;
  name: string;
  appliedAt: Date;
}

// Keep the manifest in ascending version order and leave applied migrations intact.
const migrations = [
  { version: 1, name: 'application-indexes', apply: createApplicationIndexes },
];

export class MigrationError extends Error {
  override name = 'MigrationError';
}

export async function runMigrations(target: Db): Promise<number[]> {
  if (migrations.some(({ version }, index) =>
    !Number.isSafeInteger(version) || version <= (migrations[index - 1]?.version ?? 0)
  )) {
    throw new MigrationError('MongoDB migration versions must be positive integers in strictly increasing order.');
  }

  const db = target.client.db(target.databaseName, {
    readPreference: 'primary',
    readConcern: new ReadConcern('majority'),
    writeConcern: { w: 'majority' },
  });
  const history = db.collection<AppliedMigration>('schemaMigrations');
  const applied: number[] = [];

  for (const { version, name, apply } of migrations) {
    const label = `MongoDB migration ${version} (${name})`;
    try {
      const recorded = await history.findOne({ _id: version });
      if (recorded) {
        if (recorded.name !== name) {
          throw new MigrationError(`${label} conflicts with the recorded migration name.`);
        }
        continue;
      }

      await apply(db);
      const result = await history.updateOne(
        { _id: version, name },
        { $setOnInsert: { appliedAt: new Date() } },
        { upsert: true },
      );
      if (result.upsertedCount === 1) {
        applied.push(version);
      }
    } catch (cause) {
      if (cause instanceof MigrationError) {
        throw cause;
      }
      const code = cause instanceof MongoServerError && typeof cause.code === 'number'
        ? ` (MongoDB error ${cause.code})`
        : '';
      throw new MigrationError(`${label} failed${code}.`, { cause });
    }
  }

  return applied;
}
