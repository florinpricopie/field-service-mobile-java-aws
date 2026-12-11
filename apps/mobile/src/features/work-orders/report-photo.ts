import { File } from 'expo-file-system';
import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';

const maxPhotoSide = 1_600;
const maxPhotoBytes = 5 * 1024 * 1024;

interface SourcePhoto {
  uri: string;
  width: number | null;
  height: number | null;
}

export async function prepareReportPhoto({ uri, width, height }: SourcePhoto) {
  const context = ImageManipulator.manipulate(uri);

  try {
    if (width && height && Math.max(width, height) > maxPhotoSide) {
      context.resize(width >= height ? { width: maxPhotoSide } : { height: maxPhotoSide });
    }

    const image = await context.renderAsync();
    try {
      const jpeg = await image.saveAsync({ format: SaveFormat.JPEG, compress: 0.82 });
      const photo = new File(jpeg.uri);
      const size = photo.size;
      if (size > 0 && size <= maxPhotoBytes) return photo;

      discardReportPhoto(photo);
      throw new Error('The prepared report photo is empty or exceeds 5 MiB');
    } finally {
      image.release();
    }
  } finally {
    context.release();
  }
}

export function discardReportPhoto(photo?: File) {
  try {
    if (photo?.exists) photo.delete();
  } catch {
    // A cache file can disappear before cleanup.
  }
}
