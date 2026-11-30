import { Share } from 'react-native';

/** Phones: opens the share sheet with the file's text (e.g. to email or save it). */
export async function saveTextFile(name: string, text: string): Promise<void> {
  await Share.share({ title: name, message: text });
}
