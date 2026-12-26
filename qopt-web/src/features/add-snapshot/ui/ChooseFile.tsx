import { useRef } from 'react';
import { Button, type ButtonProps } from '@/shared/ui';

/** A button that opens the file picker of the system. */
export function ChooseFile({ onFile, ...button }: { onFile: (file: File) => void } & ButtonProps) {
  const input = useRef<HTMLInputElement>(null);
  return (
    <>
      <Button variant="primary" size="large" {...button} onClick={() => input.current?.click()} />
      <input
        ref={input}
        type="file"
        hidden
        aria-label="Database copy file"
        onChange={(e) => {
          const file = e.target.files?.[0];
          // so that the same file can be chosen again after an interruption
          e.target.value = '';
          if (file) onFile(file);
        }}
      />
    </>
  );
}
