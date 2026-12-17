import { Button } from '@/shared/ui';
import styles from './AssistantPanel.module.css';

interface Props {
  listening: boolean;
  disabled?: boolean;
  onStart: () => void;
  onStop: () => void;
}

/** Starts and stops dictation into the question field (ADR 0053); shown only where the browser can recognize speech. */
export function DictationButton({ listening, disabled, onStart, onStop }: Props) {
  return (
    <Button
      icon="mic"
      aria-pressed={listening}
      className={listening ? styles.listening : undefined}
      disabled={disabled && !listening}
      onClick={listening ? onStop : onStart}
      title={listening ? 'Stop dictation' : 'Dictate the question with the microphone'}
    >
      {listening ? 'Stop dictation' : 'Dictate'}
    </Button>
  );
}
