import { MongoClient } from 'mongodb';
import { MigrationError, runMigrations } from './migrations.ts';

async function main(): Promise<void> {
  const uri = process.env.MONGODB_URI;
  const encodedName = uri?.match(/^mongodb(?:\+srv)?:\/\/[^/?#]+\/([^/?#]+)(?:\?[^#]*)?$/)?.[1];
  if (process.argv.length !== 2 || !uri || !encodedName) {
    console.error('Set MONGODB_URI to a MongoDB URI with a database name.');
    process.exitCode = 1;
    return;
  }

  try {
    const databaseName = decodeURIComponent(encodedName);
    const mongo = new MongoClient(uri, { serverSelectionTimeoutMS: 2_000 });
    let applied: number[];
    try {
      applied = await runMigrations(mongo.db(databaseName));
    } finally {
      await mongo.close();
    }
    console.log(applied.length
      ? `Applied MongoDB migrations: ${applied.join(', ')}.`
      : 'MongoDB migrations are up to date.');
  } catch (error) {
    console.error(error instanceof MigrationError
      ? error.message
      : 'Unable to initialize the MongoDB migration connection. Check the URI and MongoDB availability.');
    process.exitCode = 1;
  }
}

await main();
