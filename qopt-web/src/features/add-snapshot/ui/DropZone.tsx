import { useState, type DragEvent } from 'react';
import { cx } from '@/shared/lib/cx';
import { formatFileSize } from '@/shared/lib/format';
import { Icon, InfoTip } from '@/shared/ui';
import styles from './AddSnapshot.module.css';
import { ChooseFile } from './ChooseFile';

export function DropZone({ maxBytes, onFile }: { maxBytes: number; onFile: (file: File) => void }) {
  const [over, setOver] = useState(false);
  const onDrag = (e: DragEvent, inside: boolean) => {
    e.preventDefault();
    setOver(inside);
  };
  return (
    <div
      className={cx(styles.drop, over && styles.dropOver)}
      onDragOver={(e) => onDrag(e, true)}
      onDragLeave={(e) => onDrag(e, false)}
      onDrop={(e) => {
        onDrag(e, false);
        const file = e.dataTransfer.files[0];
        if (file) onFile(file);
      }}
    >
      <Icon name="upload" size={28} className={styles.dropIcon} />
      <h2 className={styles.lead}>Drop a database copy here</h2>
      <ChooseFile onFile={onFile}>Choose file</ChooseFile>
      <div className={styles.limit}>
        pg_dump file, up to {formatFileSize(maxBytes)}
        <InfoTip align="end">
          Made with pg_dump -Fc, PostgreSQL 9.2 to 18. Only this project uses the copy. You can delete it at
          any time.
        </InfoTip>
      </div>
    </div>
  );
}
