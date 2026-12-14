import { useEffect, useState } from 'react';
import { useDebouncedValue } from '../hooks/useDebouncedValue';
import { TextField } from './ui';

/** A text input that reports its value after typing pauses. */
export function SearchBox({ label, placeholder, value, onChange }: {
  label: string; placeholder?: string; value: string; onChange: (value: string) => void;
}) {
  const [text, setText] = useState(value);
  const debounced = useDebouncedValue(text, 350);
  useEffect(() => { if (debounced !== value) onChange(debounced); }, [debounced]);
  return <TextField label={label} type="search" placeholder={placeholder} value={text} onChange={(e) => setText(e.target.value)} />;
}
