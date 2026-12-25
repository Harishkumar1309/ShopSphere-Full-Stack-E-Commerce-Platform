const PaginationBar = ({
  page,
  totalPages,
  totalElements,
  first,
  last,
  isBusy = false,
  label = "Pagination",
  onPageChange,
}) => {
  if (!totalPages || totalPages <= 1) {
    return null;
  }

  const handlePageChange = (nextPage) => {
    onPageChange(nextPage);
    if (typeof window !== "undefined" && typeof window.scrollTo === "function") {
      const prefersReducedMotion =
        typeof window.matchMedia === "function" &&
        window.matchMedia("(prefers-reduced-motion: reduce)").matches;
      window.scrollTo({ top: 0, behavior: prefersReducedMotion ? "auto" : "smooth" });
    }
  };

  return (
    <nav className="pagination-bar" aria-label={label}>
      <button
        type="button"
        className="btn btn-sm btn-outline-primary"
        disabled={first || isBusy || page <= 0}
        onClick={() => handlePageChange(page - 1)}
      >
        Previous
      </button>
      <span className="pagination-summary" aria-live="polite">
        Page {page + 1} of {totalPages}
        {typeof totalElements === "number" ? ` · ${totalElements} total` : ""}
      </span>
      <button
        type="button"
        className="btn btn-sm btn-outline-primary"
        disabled={last || isBusy || page + 1 >= totalPages}
        onClick={() => handlePageChange(page + 1)}
      >
        Next
      </button>
    </nav>
  );
};

export default PaginationBar;
