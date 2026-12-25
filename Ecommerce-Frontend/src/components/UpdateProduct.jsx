import { useContext, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import axios from "../axios";
import AppContext from "../Context/Context";
import placeholderImage from "../assets/product-placeholder.svg";
import { DEFAULT_CATEGORIES } from "../constants/categories";
import { buildProductSpecifications } from "../utils/productSpecifications";
import { IMAGE_ACCEPT_ATTR, validateProductImage } from "../utils/productImageValidation";
import { extractApiError } from "../utils/apiError";

const toDraft = (current) => ({
  name: current.name ?? "",
  model: current.model ?? "",
  brand: current.brand ?? "",
  description: current.description ?? "",
  category: current.category ?? "",
  price: current.price ?? "",
  size: current.specifications?.size ?? "",
  color: current.specifications?.color ?? "",
  features: Array.isArray(current.specifications?.features)
    ? current.specifications.features.join("\n")
    : "",
  releaseDate: current.releaseDate?.slice(0, 10) ?? "",
});

const UpdateProduct = () => {
  const { id } = useParams();
  const { data, refreshData } = useContext(AppContext);
  const [product, setProduct] = useState(null);
  const [draft, setDraft] = useState(null);
  const [image, setImage] = useState(null);
  const [previewUrl, setPreviewUrl] = useState(placeholderImage);
  const [savedCategories, setSavedCategories] = useState([]);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    const fetchProduct = async () => {
      try {
        const response = await axios.get(`/product/${id}`);
        if (!active) {
          return;
        }
        const current = response.data;
        setProduct(current);
        setDraft(toDraft(current));
        setError("");
      } catch (requestError) {
        if (active) {
          console.error("Could not load product for editing:", requestError);
          setError(extractApiError(requestError, "Product details could not be loaded."));
        }
      }
    };
    void fetchProduct();
    return () => {
      active = false;
    };
  }, [id]);

  useEffect(() => {
    if (image) {
      const objectUrl = URL.createObjectURL(image);
      setPreviewUrl(objectUrl);
      return () => URL.revokeObjectURL(objectUrl);
    }
    setPreviewUrl(
      product?.imageName
        ? `${axios.defaults.baseURL}/product/${id}/image`
        : placeholderImage
    );
    return undefined;
  }, [id, image, product]);

  useEffect(() => {
    let active = true;
    axios.get("/categories")
      .then((response) => {
        if (active) {
          setSavedCategories(response.data.map((category) => category.name));
        }
      })
      .catch((requestError) => {
        console.error("Could not load product categories:", requestError);
      });
    return () => {
      active = false;
    };
  }, []);

  const categories = savedCategories.length
    ? [...new Set([...savedCategories, ...(product?.category ? [product.category] : [])])]
    : [...new Set([
        ...DEFAULT_CATEGORIES,
        ...data.map((item) => item.category).filter(Boolean),
        ...(product?.category ? [product.category] : []),
      ])];

  const handleSubmit = async (event) => {
    event.preventDefault();
    if (image) {
      const imageError = validateProductImage(image);
      if (imageError) {
        setError(imageError);
        return;
      }
    }

    let specifications;
    try {
      specifications = buildProductSpecifications(draft);
    } catch (validationError) {
      setError(validationError.message);
      return;
    }

    setIsSubmitting(true);
    setError("");
    setMessage("");
    const formData = new FormData();
    formData.append(
      "product",
      new Blob(
        [
          JSON.stringify({
            name: draft.name,
            model: draft.model,
            brand: draft.brand,
            description: draft.description,
            specifications,
            price: Number(draft.price),
            category: draft.category,
            releaseDate: draft.releaseDate,
          }),
        ],
        { type: "application/json" }
      )
    );
    if (image) {
      formData.append("imageFile", image);
    }
    try {
      const response = await axios.put(`/product/${id}`, formData);
      setMessage("Product updated successfully.");
      await refreshData();
      setProduct(response.data);
      setDraft(toDraft(response.data));
      setImage(null);
    } catch (requestError) {
      console.error("Could not update product:", requestError);
      setError(extractApiError(requestError, "Product could not be updated. Please try again."));
    } finally {
      setIsSubmitting(false);
    }
  };

  const updateField = (event) => {
    const { name, value } = event.target;
    setDraft((current) => ({ ...current, [name]: value }));
  };

  if (error && !draft) {
    return <main className="page-content status-panel" role="alert">{error}</main>;
  }
  if (!draft) {
    return <main className="page-content status-panel" role="status">Loading product…</main>;
  }

  return (
    <main className="page-content product-form-page">
      <section className="product-form-card">
        <h1>Update product</h1>
        <p className="field-hint mb-3">
          Stock quantity and store availability are managed separately under{" "}
          <Link to="/admin/inventory">Inventory</Link>.
        </p>
        {message && <p className="notice notice-success" role="status">{message}</p>}
        {error && <p className="notice notice-error" role="alert">{error}</p>}
        <form className="product-form" onSubmit={handleSubmit}>
          <label>
            Product name
            <input
              className="form-control"
              name="name"
              value={draft.name}
              onChange={updateField}
              required
              maxLength={120}
            />
          </label>
          <label>
            Model
            <input
              className="form-control"
              name="model"
              value={draft.model}
              onChange={updateField}
              required
              maxLength={100}
            />
          </label>
          <label>
            Brand
            <input
              className="form-control"
              name="brand"
              value={draft.brand}
              onChange={updateField}
              required
              maxLength={100}
            />
          </label>
          <label>
            Category
            <select
              className="form-select"
              name="category"
              value={draft.category}
              onChange={updateField}
              required
            >
              {categories.map((category) => (
                <option key={category} value={category}>{category}</option>
              ))}
            </select>
          </label>
          <label>
            Size or capacity
            <input
              className="form-control"
              name="size"
              value={draft.size}
              onChange={updateField}
              required
            />
          </label>
          <label>
            Color
            <input
              className="form-control"
              name="color"
              value={draft.color}
              onChange={updateField}
              required
            />
          </label>
          <label className="form-field-wide">
            Key features
            <textarea
              className="form-control"
              name="features"
              value={draft.features}
              onChange={updateField}
              required
              rows={3}
            />
            <span className="field-hint">Enter one feature per line, or separate features with commas.</span>
          </label>
          <label className="form-field-wide">
            Description
            <textarea
              className="form-control"
              name="description"
              value={draft.description}
              onChange={updateField}
              required
              rows={4}
              maxLength={1000}
            />
          </label>
          <label>
            Price (INR)
            <input
              className="form-control"
              name="price"
              type="number"
              min="0.01"
              step="0.01"
              value={draft.price}
              onChange={updateField}
              required
            />
          </label>
          <label>
            Release date
            <input
              className="form-control"
              name="releaseDate"
              type="date"
              value={draft.releaseDate}
              onChange={updateField}
              required
            />
          </label>
          <label className="form-field-wide">
            Product image (optional; existing image is kept if unchanged)
            <img className="product-image-preview" src={previewUrl} alt="Product preview" />
            <input
              className="form-control"
              type="file"
              accept={IMAGE_ACCEPT_ATTR}
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (file) {
                  const imageError = validateProductImage(file);
                  if (imageError) {
                    setError(imageError);
                    setImage(null);
                    return;
                  }
                }
                setError("");
                setImage(file ?? null);
              }}
            />
          </label>
          <div className="form-actions form-field-wide">
            <Link className="btn btn-link form-cancel-button" to="/admin/products">
              Cancel
            </Link>
            <button
              className="btn btn-primary form-submit-button"
              type="submit"
              disabled={isSubmitting}
            >
              {isSubmitting ? "Saving…" : "Save changes"}
            </button>
          </div>
        </form>
      </section>
    </main>
  );
};

export default UpdateProduct;
