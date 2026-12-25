import { useContext, useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import axios from "../axios";
import AppContext from "../Context/Context";
import { useAuth } from "../Context/useAuth";
import { useNotifications } from "../Context/useNotifications";
import { unwrapPage } from "../utils/pagination";
import { safeGetItem, safeSetItem } from "../utils/storage";

const Navbar = () => {
  const { cartCount } = useContext(AppContext);
  const { user, logout } = useAuth();
  const { notify } = useNotifications();
  const [theme, setTheme] = useState(
    () => safeGetItem("theme", "light-theme") === "dark-theme"
      ? "dark-theme"
      : "light-theme"
  );
  const [categories, setCategories] = useState([]);
  const [categoriesError, setCategoriesError] = useState(false);
  const [categoriesLoading, setCategoriesLoading] = useState(true);
  const [query, setQuery] = useState("");
  const [searchResults, setSearchResults] = useState([]);
  const [searchMessage, setSearchMessage] = useState("");
  const [isSearching, setIsSearching] = useState(false);
  const [isSearchOpen, setIsSearchOpen] = useState(false);
  const [activeResultIndex, setActiveResultIndex] = useState(-1);
  const searchWrapperRef = useRef(null);
  const searchInputRef = useRef(null);
  const collapseRef = useRef(null);
  const navigate = useNavigate();
  const location = useLocation();

  const closeMobileMenu = () => {
    const collapseEl = collapseRef.current;
    if (!collapseEl || !collapseEl.classList.contains("show")) {
      return;
    }
    const bsCollapse = window.bootstrap?.Collapse?.getInstance(collapseEl);
    if (bsCollapse) {
      bsCollapse.hide();
    } else {
      collapseEl.classList.remove("show");
    }
    const toggler = document.querySelector('[data-bs-target="#navbarContent"]');
    toggler?.setAttribute("aria-expanded", "false");
  };

  useEffect(() => {
    document.body.className = theme;
    document.documentElement.setAttribute(
      "data-bs-theme",
      theme === "dark-theme" ? "dark" : "light"
    );
    safeSetItem("theme", theme);
  }, [theme]);

  useEffect(() => {
    let active = true;
    setCategoriesLoading(true);
    setCategoriesError(false);
    axios.get("/categories")
      .then((response) => {
        if (active) {
          setCategories(Array.isArray(response.data) ? response.data : []);
        }
      })
      .catch((error) => {
        if (active) {
          console.error("Could not load categories:", error);
          setCategoriesError(true);
        }
      })
      .finally(() => {
        if (active) {
          setCategoriesLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    closeMobileMenu();
    setIsSearchOpen(false);
    setActiveResultIndex(-1);
  }, [location.pathname, location.search]);

  useEffect(() => {
    const handleOutsideClick = (event) => {
      if (searchWrapperRef.current && !searchWrapperRef.current.contains(event.target)) {
        setIsSearchOpen(false);
        setActiveResultIndex(-1);
      }
    };
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  useEffect(() => {
    const keyword = query.trim();
    if (!keyword) {
      setSearchResults([]);
      setSearchMessage("");
      setIsSearching(false);
      setActiveResultIndex(-1);
      return undefined;
    }

    const controller = new AbortController();
    const timeout = window.setTimeout(async () => {
      setIsSearching(true);
      setSearchMessage("");
      try {
        const response = await axios.get("/products/search", {
          params: { keyword, page: 0, size: 8 },
          signal: controller.signal,
        });
        const items = unwrapPage(response.data).content;
        setSearchResults(items);
        setActiveResultIndex(-1);
        setSearchMessage(items.length ? "" : "No matching products found.");
      } catch (error) {
        if (error.code !== "ERR_CANCELED") {
          console.error("Product search failed:", error);
          setSearchMessage("Search is temporarily unavailable.");
          setSearchResults([]);
          setActiveResultIndex(-1);
        }
      } finally {
        if (!controller.signal.aborted) {
          setIsSearching(false);
        }
      }
    }, 250);

    return () => {
      window.clearTimeout(timeout);
      controller.abort();
    };
  }, [query]);

  const selectCategory = (categoryName) => {
    closeMobileMenu();
    if (!categoryName) {
      navigate("/");
      return;
    }
    navigate(`/?category=${encodeURIComponent(categoryName)}`);
  };

  const navigateToSearchResult = (productId) => {
    setQuery("");
    setSearchResults([]);
    setIsSearchOpen(false);
    setActiveResultIndex(-1);
    closeMobileMenu();
    navigate(`/product/${productId}`);
  };

  const handleSearchKeyDown = (event) => {
    if (event.key === "Escape") {
      event.preventDefault();
      setIsSearchOpen(false);
      setActiveResultIndex(-1);
      searchInputRef.current?.focus();
      return;
    }
    if (!isSearchOpen && (event.key === "ArrowDown" || event.key === "ArrowUp")) {
      if (query.trim()) {
        setIsSearchOpen(true);
      }
      return;
    }
    if (event.key === "ArrowDown") {
      if (searchResults.length === 0) return;
      event.preventDefault();
      setActiveResultIndex((current) => (current + 1) % searchResults.length);
    } else if (event.key === "ArrowUp") {
      if (searchResults.length === 0) return;
      event.preventDefault();
      setActiveResultIndex((current) =>
        current <= 0 ? searchResults.length - 1 : current - 1
      );
    } else if (event.key === "Enter" && isSearchOpen && activeResultIndex >= 0) {
      const selected = searchResults[activeResultIndex];
      if (selected) {
        event.preventDefault();
        navigateToSearchResult(selected.id);
      }
    }
  };

  const handleSearchBlur = (event) => {
    if (searchWrapperRef.current && !searchWrapperRef.current.contains(event.relatedTarget)) {
      setIsSearchOpen(false);
      setActiveResultIndex(-1);
    }
  };

  const handleLogout = async () => {
    try {
      await logout();
      closeMobileMenu();
      notify("You have been signed out.", { type: "info" });
      navigate("/");
    } catch (error) {
      console.error("Could not sign out:", error);
      notify("Sign out could not be completed. Please try again.", { type: "error" });
    }
  };

  if (location.pathname.startsWith("/admin")) {
    return null;
  }

  const showDropdown = isSearchOpen && Boolean(query.trim());
  const activeOptionId =
    showDropdown && activeResultIndex >= 0 && searchResults[activeResultIndex]
      ? `search-option-${searchResults[activeResultIndex].id}`
      : undefined;

  return (
    <header>
      <nav className="navbar navbar-expand-lg fixed-top" aria-label="Main navigation">
        <div className="container-fluid">
          <Link className="navbar-brand" to="/" onClick={closeMobileMenu}>
            ShopSphere
          </Link>
          <button
            className="navbar-toggler"
            type="button"
            data-bs-toggle="collapse"
            data-bs-target="#navbarContent"
            aria-controls="navbarContent"
            aria-expanded="false"
            aria-label="Toggle navigation"
          >
            <span className="navbar-toggler-icon" />
          </button>
          <div className="collapse navbar-collapse" id="navbarContent" ref={collapseRef}>
            <ul className="navbar-nav me-auto mb-2 mb-lg-0">
              <li className="nav-item">
                <Link className="nav-link" to="/" onClick={closeMobileMenu}>Home</Link>
              </li>
              <li className="nav-item dropdown">
                <button
                  className="nav-link dropdown-toggle"
                  type="button"
                  data-bs-toggle="dropdown"
                  aria-expanded="false"
                >
                  Categories
                </button>
                <ul className="dropdown-menu">
                  <li>
                    <button
                      className="dropdown-item"
                      type="button"
                      onClick={() => selectCategory("")}
                    >
                      All products
                    </button>
                  </li>
                  {categoriesLoading && (
                    <li><span className="dropdown-item-text text-muted">Loading categories…</span></li>
                  )}
                  {!categoriesLoading && categoriesError && (
                    <li><span className="dropdown-item-text text-danger">Categories unavailable</span></li>
                  )}
                  {!categoriesLoading && !categoriesError && categories.length === 0 && (
                    <li><span className="dropdown-item-text text-muted">No categories yet</span></li>
                  )}
                  {!categoriesLoading && !categoriesError && categories.map((category) => (
                    <li key={category.id}>
                      <button
                        className="dropdown-item"
                        type="button"
                        onClick={() => selectCategory(category.name)}
                      >
                        {category.name}
                      </button>
                    </li>
                  ))}
                </ul>
              </li>
              {user?.role === "CUSTOMER" && (
                <li className="nav-item">
                  <Link className="nav-link" to="/orders" onClick={closeMobileMenu}>My orders</Link>
                </li>
              )}
              {user?.role === "CUSTOMER" && (
                <li className="nav-item">
                  <Link className="nav-link" to="/profile" onClick={closeMobileMenu}>Profile</Link>
                </li>
              )}
              {user?.role === "ADMIN" && (
                <li className="nav-item">
                  <Link className="nav-link" to="/admin" onClick={closeMobileMenu}>Admin dashboard</Link>
                </li>
              )}
            </ul>
            <button
              className="theme-btn"
              type="button"
              onClick={() =>
                setTheme((current) =>
                  current === "dark-theme" ? "light-theme" : "dark-theme"
                )
              }
              aria-label={`Switch to ${theme === "dark-theme" ? "light" : "dark"} theme`}
            >
              <i
                className={`bi ${theme === "dark-theme" ? "bi-sun-fill" : "bi-moon-fill"}`}
                aria-hidden="true"
              />
            </button>
            <div className="nav-actions">
              {user?.role !== "ADMIN" && (
                <Link
                  className="nav-link cart-link"
                  to="/cart"
                  onClick={closeMobileMenu}
                  aria-label={`Cart, ${cartCount} items`}
                >
                  <i className="bi bi-cart" aria-hidden="true" />
                  <span>Cart</span>
                  <span className="cart-count" aria-live="polite">{cartCount}</span>
                </Link>
              )}
              {!user ? (
                <div className="auth-nav-links">
                  <Link className="nav-link" to="/login" onClick={closeMobileMenu}>Sign in</Link>
                  <Link className="btn btn-primary nav-register-link" to="/register" onClick={closeMobileMenu}>Create account</Link>
                </div>
              ) : (
                <button className="nav-link nav-logout-button" type="button" onClick={() => void handleLogout()}>
                  <i className="bi bi-box-arrow-right" aria-hidden="true" />
                  Sign out
                </button>
              )}
              <div className="search-control" ref={searchWrapperRef} onBlur={handleSearchBlur}>
                <label className="visually-hidden" htmlFor="product-search">
                  Search products
                </label>
                <input
                  ref={searchInputRef}
                  id="product-search"
                  className="form-control"
                  type="search"
                  role="combobox"
                  aria-autocomplete="list"
                  aria-expanded={showDropdown}
                  aria-controls="product-search-results"
                  aria-activedescendant={activeOptionId}
                  placeholder="Search products"
                  value={query}
                  onFocus={() => {
                    if (query.trim()) {
                      setIsSearchOpen(true);
                    }
                  }}
                  onChange={(event) => {
                    setQuery(event.target.value);
                    setIsSearchOpen(Boolean(event.target.value.trim()));
                  }}
                  onKeyDown={handleSearchKeyDown}
                />
                <span className="sr-status" aria-live="polite">
                  {showDropdown
                    ? isSearching
                      ? "Searching products."
                      : searchResults.length
                        ? `${searchResults.length} search results available.`
                        : searchMessage
                    : ""}
                </span>
                {showDropdown && (
                  <div className="search-results">
                    {isSearching ? (
                      <p>Searching…</p>
                    ) : searchResults.length ? (
                      <ul
                        id="product-search-results"
                        role="listbox"
                        aria-label="Product search results"
                        className="search-results-list"
                      >
                        {searchResults.map((product, index) => (
                          <li
                            key={product.id}
                            id={`search-option-${product.id}`}
                            role="option"
                            aria-selected={index === activeResultIndex}
                            className={index === activeResultIndex ? "search-option active" : "search-option"}
                            onMouseEnter={() => setActiveResultIndex(index)}
                            onMouseDown={(event) => {
                              // Prevent input blur before navigation fires.
                              event.preventDefault();
                              navigateToSearchResult(product.id);
                            }}
                          >
                            <Link
                              to={`/product/${product.id}`}
                              tabIndex={-1}
                              onClick={(event) => {
                                event.preventDefault();
                                navigateToSearchResult(product.id);
                              }}
                            >
                              {product.name}
                            </Link>
                          </li>
                        ))}
                      </ul>
                    ) : (
                      <p id="product-search-results">{searchMessage || "Type to search products."}</p>
                    )}
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      </nav>
    </header>
  );
};

export default Navbar;
