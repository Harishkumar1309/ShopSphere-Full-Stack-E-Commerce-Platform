import { Button, Modal } from "react-bootstrap";

const ConfirmDialog = ({
  show,
  title,
  message,
  confirmLabel = "Confirm",
  confirmVariant = "danger",
  isBusy = false,
  onCancel,
  onConfirm,
}) => (
  <Modal
    show={show}
    onHide={isBusy ? undefined : onCancel}
    centered
    aria-labelledby="confirm-dialog-title"
  >
    <Modal.Header closeButton={!isBusy}>
      <Modal.Title id="confirm-dialog-title">{title}</Modal.Title>
    </Modal.Header>
    <Modal.Body>
      <p className="mb-0">{message}</p>
    </Modal.Body>
    <Modal.Footer>
      <Button variant="secondary" onClick={onCancel} disabled={isBusy}>
        Cancel
      </Button>
      <Button variant={confirmVariant} onClick={onConfirm} disabled={isBusy}>
        {isBusy ? "Please wait…" : confirmLabel}
      </Button>
    </Modal.Footer>
  </Modal>
);

export default ConfirmDialog;
