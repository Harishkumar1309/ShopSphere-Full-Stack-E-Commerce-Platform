import { useCallback, useEffect, useState } from "react";
import API from "../axios";
import { useAuth } from "../Context/useAuth";
import ConfirmDialog from "./ConfirmDialog";
import { extractApiError } from "../utils/apiError";

const EMPTY_ADDRESS = {
  label: "Home",
  recipientName: "",
  phone: "",
  line1: "",
  line2: "",
  city: "",
  region: "",
  postalCode: "",
  country: "India",
  defaultAddress: false,
};

const CustomerProfile = () => {
  const { refreshUser } = useAuth();
  const [profile, setProfile] = useState({ fullName: "", email: "", phone: "" });
  const [addresses, setAddresses] = useState([]);
  const [addressDraft, setAddressDraft] = useState(EMPTY_ADDRESS);
  const [editingAddressId, setEditingAddressId] = useState(null);
  const [passwordDraft, setPasswordDraft] = useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [isLoading, setIsLoading] = useState(true);
  const [isSavingProfile, setIsSavingProfile] = useState(false);
  const [isSavingPassword, setIsSavingPassword] = useState(false);
  const [isSavingAddress, setIsSavingAddress] = useState(false);
  const [addressToDelete, setAddressToDelete] = useState(null);
  const [isDeletingAddress, setIsDeletingAddress] = useState(false);

  const loadAccount = useCallback(async () => {
    setIsLoading(true);
    setError("");
    try {
      const [accountResponse, addressResponse] = await Promise.all([
        API.get("/me"),
        API.get("/addresses"),
      ]);
      setProfile({
        fullName: accountResponse.data.fullName,
        email: accountResponse.data.email,
        phone: accountResponse.data.phone || "",
      });
      setAddresses(addressResponse.data);
    } catch (requestError) {
      setError(extractApiError(requestError, "Your account details could not be loaded."));
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAccount();
  }, [loadAccount]);

  const submitProfile = async (event) => {
    event.preventDefault();
    if (isSavingProfile) return;
    setIsSavingProfile(true);
    setError("");
    setMessage("");
    try {
      const response = await API.put("/me", {
        fullName: profile.fullName,
        phone: profile.phone,
      });
      setProfile((current) => ({ ...current, ...response.data }));
      await refreshUser();
      setMessage("Profile details saved.");
    } catch (requestError) {
      setError(extractApiError(requestError, "Profile details could not be saved."));
    } finally {
      setIsSavingProfile(false);
    }
  };

  const submitPassword = async (event) => {
    event.preventDefault();
    if (isSavingPassword) return;
    setError("");
    setMessage("");
    if (passwordDraft.newPassword !== passwordDraft.confirmPassword) {
      setError("New password and confirmation do not match.");
      return;
    }
    setIsSavingPassword(true);
    try {
      await API.put("/me/password", {
        currentPassword: passwordDraft.currentPassword,
        newPassword: passwordDraft.newPassword,
      });
      setPasswordDraft({ currentPassword: "", newPassword: "", confirmPassword: "" });
      setMessage("Password updated successfully. Other active sessions have been signed out.");
    } catch (requestError) {
      setError(extractApiError(requestError, "Password could not be updated."));
    } finally {
      setIsSavingPassword(false);
    }
  };

  const submitAddress = async (event) => {
    event.preventDefault();
    if (isSavingAddress) return;
    setIsSavingAddress(true);
    setError("");
    setMessage("");
    try {
      if (editingAddressId) {
        await API.put(`/addresses/${editingAddressId}`, addressDraft);
      } else {
        await API.post("/addresses", addressDraft);
      }
      setAddressDraft(EMPTY_ADDRESS);
      setEditingAddressId(null);
      await loadAccount();
      setMessage("Delivery address saved.");
    } catch (requestError) {
      if (requestError.response?.status === 404 && editingAddressId) {
        setEditingAddressId(null);
        setAddressDraft(EMPTY_ADDRESS);
        await loadAccount();
      }
      setError(extractApiError(requestError, "Delivery address could not be saved."));
    } finally {
      setIsSavingAddress(false);
    }
  };

  const editAddress = (address) => {
    setEditingAddressId(address.id);
    setAddressDraft({
      label: address.label,
      recipientName: address.recipientName,
      phone: address.phone,
      line1: address.line1,
      line2: address.line2 || "",
      city: address.city,
      region: address.region,
      postalCode: address.postalCode,
      country: address.country,
      defaultAddress: address.defaultAddress,
    });
  };

  const confirmDeleteAddress = async () => {
    if (!addressToDelete || isDeletingAddress) return;
    setIsDeletingAddress(true);
    setError("");
    setMessage("");
    try {
      const id = addressToDelete.id;
      await API.delete(`/addresses/${id}`);
      if (editingAddressId === id) {
        setEditingAddressId(null);
        setAddressDraft(EMPTY_ADDRESS);
      }
      setAddressToDelete(null);
      await loadAccount();
      setMessage("Delivery address removed.");
    } catch (requestError) {
      setAddressToDelete(null);
      setError(extractApiError(requestError, "Delivery address could not be removed."));
    } finally {
      setIsDeletingAddress(false);
    }
  };

  if (isLoading) {
    return <main className="page-content status-panel" role="status">Loading your profile…</main>;
  }

  return (
    <main className="page-content customer-page">
      <header className="customer-page-heading">
        <div>
          <p className="form-eyebrow">Your account</p>
          <h1>Profile &amp; addresses</h1>
          <p>Keep your account and delivery information up to date.</p>
        </div>
      </header>
      {message && <p className="notice notice-success" role="status">{message}</p>}
      {error && <p className="notice notice-error" role="alert">{error}</p>}

      <div className="profile-layout">
        <section className="profile-card" aria-labelledby="profile-details-title">
          <h2 id="profile-details-title">Personal details</h2>
          <form className="account-access-form" onSubmit={(event) => void submitProfile(event)}>
            <label>
              Full name
              <input
                className="form-control"
                value={profile.fullName}
                onChange={(event) => setProfile((current) => ({ ...current, fullName: event.target.value }))}
                required
                maxLength={120}
              />
            </label>
            <label>
              Email address
              <input className="form-control" value={profile.email} readOnly />
              <span className="field-hint">Contact support if you need to change your email.</span>
            </label>
            <label>
              Phone number
              <input
                className="form-control"
                type="tel"
                autoComplete="tel"
                value={profile.phone}
                onChange={(event) => setProfile((current) => ({ ...current, phone: event.target.value }))}
                maxLength={40}
              />
            </label>
            <button className="btn btn-primary" type="submit" disabled={isSavingProfile}>
              {isSavingProfile ? "Saving…" : "Save profile"}
            </button>
          </form>

          <h2 className="profile-section-title">Change password</h2>
          <form className="account-access-form" onSubmit={(event) => void submitPassword(event)}>
            <label>
              Current password
              <input
                className="form-control"
                type="password"
                autoComplete="current-password"
                value={passwordDraft.currentPassword}
                onChange={(event) =>
                  setPasswordDraft((current) => ({ ...current, currentPassword: event.target.value }))
                }
                required
              />
            </label>
            <label>
              New password
              <input
                className="form-control"
                type="password"
                autoComplete="new-password"
                value={passwordDraft.newPassword}
                onChange={(event) =>
                  setPasswordDraft((current) => ({ ...current, newPassword: event.target.value }))
                }
                required
                minLength={12}
                maxLength={72}
              />
              <span className="field-hint">Use at least 12 characters.</span>
            </label>
            <label>
              Confirm new password
              <input
                className="form-control"
                type="password"
                autoComplete="new-password"
                value={passwordDraft.confirmPassword}
                onChange={(event) =>
                  setPasswordDraft((current) => ({ ...current, confirmPassword: event.target.value }))
                }
                required
                minLength={12}
                maxLength={72}
              />
            </label>
            <button className="btn btn-outline-primary" type="submit" disabled={isSavingPassword}>
              {isSavingPassword ? "Updating…" : "Update password"}
            </button>
          </form>
        </section>

        <section className="profile-card" aria-labelledby="addresses-title">
          <h2 id="addresses-title">Delivery addresses</h2>
          <div className="saved-address-list">
            {addresses.map((address) => (
              <article className="saved-address-card" key={address.id}>
                <div>
                  <strong>{address.label}{address.defaultAddress ? " · Default" : ""}</strong>
                  <p>{address.recipientName} · {address.phone}</p>
                  <p>
                    {address.line1}{address.line2 ? `, ${address.line2}` : ""}, {address.city},
                    {" "}{address.region} {address.postalCode}, {address.country}
                  </p>
                </div>
                <div className="saved-address-actions">
                  <button className="btn btn-sm btn-outline-primary" type="button" onClick={() => editAddress(address)}>
                    Edit
                  </button>
                  <button
                    className="btn btn-sm btn-outline-danger"
                    type="button"
                    disabled={isDeletingAddress}
                    onClick={() => setAddressToDelete(address)}
                  >
                    Remove
                  </button>
                </div>
              </article>
            ))}
            {addresses.length === 0 && <p className="empty-cart">Add a delivery address to check out.</p>}
          </div>

          <h3 className="profile-section-title">{editingAddressId ? "Edit address" : "Add an address"}</h3>
          <form className="address-form" onSubmit={(event) => void submitAddress(event)}>
            <label>
              Address label
              <input
                className="form-control"
                value={addressDraft.label}
                onChange={(event) => setAddressDraft((current) => ({ ...current, label: event.target.value }))}
                required
                maxLength={60}
              />
            </label>
            <label>
              Recipient name
              <input
                className="form-control"
                value={addressDraft.recipientName}
                onChange={(event) => setAddressDraft((current) => ({ ...current, recipientName: event.target.value }))}
                required
                maxLength={120}
              />
            </label>
            <label>
              Phone
              <input
                className="form-control"
                type="tel"
                value={addressDraft.phone}
                onChange={(event) => setAddressDraft((current) => ({ ...current, phone: event.target.value }))}
                required
                maxLength={40}
              />
            </label>
            <label className="address-field-wide">
              Address line 1
              <input
                className="form-control"
                value={addressDraft.line1}
                onChange={(event) => setAddressDraft((current) => ({ ...current, line1: event.target.value }))}
                required
                maxLength={200}
              />
            </label>
            <label className="address-field-wide">
              Address line 2 (optional)
              <input
                className="form-control"
                value={addressDraft.line2}
                onChange={(event) => setAddressDraft((current) => ({ ...current, line2: event.target.value }))}
                maxLength={200}
              />
            </label>
            {["city", "region", "postalCode", "country"].map((field) => (
              <label key={field}>
                {field === "postalCode" ? "Postal code" : field[0].toUpperCase() + field.slice(1)}
                <input
                  className="form-control"
                  value={addressDraft[field]}
                  onChange={(event) => setAddressDraft((current) => ({ ...current, [field]: event.target.value }))}
                  required
                  maxLength={field === "postalCode" ? 20 : field === "country" ? 80 : 100}
                />
              </label>
            ))}
            <label className="address-default-field">
              <input
                type="checkbox"
                checked={addressDraft.defaultAddress}
                onChange={(event) =>
                  setAddressDraft((current) => ({ ...current, defaultAddress: event.target.checked }))
                }
              />
              Set as default delivery address
            </label>
            <div className="address-form-actions address-field-wide">
              {editingAddressId && (
                <button
                  className="btn btn-link"
                  type="button"
                  onClick={() => {
                    setEditingAddressId(null);
                    setAddressDraft(EMPTY_ADDRESS);
                  }}
                >
                  Cancel edit
                </button>
              )}
              <button className="btn btn-primary" type="submit" disabled={isSavingAddress}>
                {isSavingAddress ? "Saving…" : editingAddressId ? "Save address" : "Add address"}
              </button>
            </div>
          </form>
        </section>
      </div>
      <ConfirmDialog
        show={Boolean(addressToDelete)}
        title="Remove delivery address"
        message={
          addressToDelete
            ? `Remove “${addressToDelete.label}” (${addressToDelete.line1})?`
            : ""
        }
        confirmLabel="Remove address"
        isBusy={isDeletingAddress}
        onCancel={() => setAddressToDelete(null)}
        onConfirm={() => void confirmDeleteAddress()}
      />
    </main>
  );
};

export default CustomerProfile;
