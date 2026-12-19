import { Asset } from 'expo-asset';
import { File, Paths } from 'expo-file-system';
import { launchCameraAsync, requestCameraPermissionsAsync } from 'expo-image-picker';
import { useEffect, useRef, useState } from 'react';
import { Linking } from 'react-native';
import { discardReportPhoto, prepareReportPhoto } from './report-photo';

interface PhotoFeedback {
  message: string;
  showSettings?: boolean;
}

export function useReportPhoto() {
  const [photo, setPhoto] = useState<File>();
  const [loadingPhoto, setLoadingPhoto] = useState(false);
  const [feedback, setFeedback] = useState<PhotoFeedback>();
  const currentPhoto = useRef<File>(undefined);
  const mounted = useRef(false);
  const loading = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      discardReportPhoto(currentPhoto.current);
      currentPhoto.current = undefined;
    };
  }, []);

  async function selectPhoto(load: () => Promise<File | undefined>, failureMessage: string) {
    if (loading.current) return;
    loading.current = true;
    setLoadingPhoto(true);
    setFeedback(undefined);

    try {
      const next = await load();
      if (!next) return;
      if (!mounted.current) {
        discardReportPhoto(next);
        return;
      }

      discardReportPhoto(currentPhoto.current);
      currentPhoto.current = next;
      setPhoto(next);
    } catch {
      if (mounted.current) setFeedback({ message: failureMessage });
    } finally {
      loading.current = false;
      if (mounted.current) setLoadingPhoto(false);
    }
  }

  function takePhoto() {
    return selectPhoto(async () => {
      const permission = await requestCameraPermissionsAsync();
      if (!mounted.current) return;
      if (!permission.granted) {
        setFeedback(permission.canAskAgain
          ? { message: 'Allow camera access and try again.' }
          : { message: 'Enable camera access in the app settings.', showSettings: true });
        return;
      }

      const result = await launchCameraAsync({ mediaTypes: ['images'] });
      if (result.canceled) return;
      const [image] = result.assets;
      if (!image) throw new Error('The camera did not return a photo');

      try {
        if (mounted.current) return await prepareReportPhoto(image);
      } finally {
        const cachePrefix = `${Paths.cache.uri.replace(/\/$/, '')}/`;
        if (image.uri.startsWith(cachePrefix)) discardReportPhoto(new File(image.uri));
      }
    }, 'Could not take or prepare the photo. Try again.');
  }

  function attachDemoPhoto() {
    if (__DEV__) {
      return selectPhoto(async () => {
        const asset = Asset.fromModule(require('../assets/demo-repair.jpg'));
        await asset.downloadAsync();
        if (!asset.localUri) throw new Error('The demo photo is not available locally');
        if (mounted.current) {
          return prepareReportPhoto({ uri: asset.localUri, width: asset.width, height: asset.height });
        }
      }, 'Could not load the demo photo.');
    }
  }

  async function openCameraSettings() {
    try {
      await Linking.openSettings();
    } catch {
      if (mounted.current) {
        setFeedback({ message: 'Open the app settings manually to enable camera access.' });
      }
    }
  }

  return { photo, loadingPhoto, feedback, takePhoto, attachDemoPhoto, openCameraSettings };
}
