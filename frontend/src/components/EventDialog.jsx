import EventDetail from './EventDetail';
import { Dialog } from './ui';

export default function EventDialog({ id, onClose }) {
  return id ? <Dialog title="事件详情" side onClose={onClose}><EventDetail id={id} /></Dialog> : null;
}
